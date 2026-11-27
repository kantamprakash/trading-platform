package in.trading.backend.kite;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import in.trading.backend.audit.AuditLog;
import in.trading.backend.config.TradingProperties;
import in.trading.backend.security.TokenCipher;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Owns the daily Zerodha login: the anti-CSRF state, exchanging the request
 * token, storing the access token encrypted, and clearing it on logout or expiry.
 */
@Service
public class BrokerSessionService {

    private static final Logger log = LoggerFactory.getLogger(BrokerSessionService.class);
    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalTime KITE_TOKEN_EXPIRY = LocalTime.of(6, 0);
    private static final Duration STATE_TTL = Duration.ofMinutes(10);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TradingProperties.Kite cfg;
    private final KiteClient kite;
    private final JdbcTemplate jdbc;
    private final AuditLog audit;
    private final TransactionTemplate tx;
    private final TokenCipher cipher;
    private final AtomicReference<PendingState> pendingState = new AtomicReference<>();

    public BrokerSessionService(TradingProperties properties, KiteClient kite,
                                JdbcTemplate jdbc, AuditLog audit, TransactionTemplate tx,
                                TokenCipher cipher) {
        this.cfg = properties.kite();
        this.kite = kite;
        this.jdbc = jdbc;
        this.audit = audit;
        this.tx = tx;
        this.cipher = cipher;
    }

    public record ActiveSession(String userId, String userName, Instant expiresAt, String accessToken) {
    }

    private record PendingState(String value, Instant createdAt) {
    }

    public boolean configured() {
        return cfg.configured();
    }

    /** Starts a login: returns the Zerodha URL to send the browser to. */
    public String beginLogin() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String state = HexFormat.of().formatHex(bytes);
        pendingState.set(new PendingState(state, Instant.now()));
        return kite.loginUrl(state);
    }

    /**
     * Validates the callback state (single use) and stores the new session.
     * Only the database writes run in a transaction, so a rejected login is
     * still audited and the Kite HTTP call does not hold a DB connection.
     */
    public ActiveSession completeLogin(String requestToken, String state) {
        PendingState expected = pendingState.getAndSet(null);
        if (expected == null || state == null
                || Instant.now().isAfter(expected.createdAt().plus(STATE_TTL))
                || !MessageDigest.isEqual(expected.value().getBytes(StandardCharsets.UTF_8),
                                          state.getBytes(StandardCharsets.UTF_8))) {
            audit.record("system", "KITE_LOGIN_REJECTED", Map.of("reason", "invalid state"));
            throw new IllegalArgumentException("Login link expired or invalid. Please try again.");
        }

        KiteDtos.SessionData data = kite.createSession(requestToken);
        Instant expiresAt = nextExpiry(Instant.now());
        String encrypted = cipher.encrypt(data.accessToken());

        tx.executeWithoutResult(t -> {
            jdbc.update("delete from broker_sessions");
            jdbc.update("insert into broker_sessions (user_id, access_token_encrypted, expires_at) values (?, ?, ?)",
                    data.userId(), encrypted, Timestamp.from(expiresAt));
            audit.record(data.userId(), "KITE_LOGIN", Map.of("expiresAt", expiresAt.toString()));
        });
        log.info("Zerodha session created for {} until {}", data.userId(), expiresAt);
        return new ActiveSession(data.userId(), data.userName(), expiresAt, data.accessToken());
    }

    public Optional<ActiveSession> current() {
        if (!configured()) {
            return Optional.empty();
        }
        return jdbc.query("""
                        select user_id, access_token_encrypted, expires_at from broker_sessions
                        where expires_at > now() order by created_at desc limit 1""",
                (rs, i) -> new ActiveSession(
                        rs.getString("user_id"), null,
                        rs.getTimestamp("expires_at").toInstant(),
                        cipher.decrypt(rs.getString("access_token_encrypted"))))
                .stream().findFirst();
    }

    public void logout() {
        current().ifPresent(s -> {
            try {
                kite.invalidateSession(s.accessToken());
            } catch (KiteClient.KiteException e) {
                log.warn("Kite logout call failed: {}", e.getMessage());
            }
            audit.record(s.userId(), "KITE_LOGOUT", Map.of());
        });
        jdbc.update("delete from broker_sessions");
    }

    /** Called when Kite rejects the token so the UI asks for a fresh login. */
    public void markExpired() {
        jdbc.update("delete from broker_sessions");
        audit.record("system", "KITE_SESSION_EXPIRED", Map.of());
    }

    /** Kite access tokens are valid until 06:00 IST the next morning. */
    static Instant nextExpiry(Instant now) {
        ZonedDateTime ist = now.atZone(IST);
        ZonedDateTime expiry = ist.toLocalDate().atTime(KITE_TOKEN_EXPIRY).atZone(IST);
        if (!ist.isBefore(expiry)) {
            expiry = expiry.plusDays(1);
        }
        return expiry.toInstant();
    }
}
