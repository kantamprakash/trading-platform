package in.trading.backend.security;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Dashboard users, password checks and lockout after repeated failures. */
@Service
public class UserAccounts {

    static final int MAX_FAILED_ATTEMPTS = 5;
    static final int LOCK_MINUTES = 15;

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final TokenCipher cipher;
    /** Compared against when the username is unknown, so timing doesn't reveal valid names. */
    private final String dummyHash;

    public UserAccounts(JdbcTemplate jdbc, PasswordEncoder encoder, TokenCipher cipher) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.cipher = cipher;
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    public record User(long id, String username, String passwordHash, String totpSecretEncrypted,
                       long totpLastStep, Instant lockedUntil) {

        public boolean totpEnrolled() {
            return totpSecretEncrypted != null;
        }

        public boolean locked(Instant now) {
            return lockedUntil != null && lockedUntil.isAfter(now);
        }
    }

    public enum Outcome { OK, INVALID, LOCKED }

    public record PasswordResult(Outcome outcome, User user) {
    }

    public PasswordResult checkPassword(String username, String password) {
        Optional<User> found = findByUsername(username);
        if (found.isEmpty()) {
            encoder.matches(password, dummyHash);
            return new PasswordResult(Outcome.INVALID, null);
        }
        User user = found.get();
        if (user.locked(Instant.now())) {
            return new PasswordResult(Outcome.LOCKED, user);
        }
        if (!encoder.matches(password, user.passwordHash())) {
            return new PasswordResult(recordFailure(user.id()) ? Outcome.LOCKED : Outcome.INVALID, user);
        }
        return new PasswordResult(Outcome.OK, user);
    }

    /** @return true if this failure locked the account */
    public boolean recordFailure(long userId) {
        jdbc.update("""
                update app_users set
                  failed_attempts = case when failed_attempts + 1 >= ? then 0 else failed_attempts + 1 end,
                  locked_until    = case when failed_attempts + 1 >= ? then now() + make_interval(mins => ?)
                                         else locked_until end
                where id = ?""", MAX_FAILED_ATTEMPTS, MAX_FAILED_ATTEMPTS, LOCK_MINUTES, userId);
        return findById(userId).map(u -> u.locked(Instant.now())).orElse(false);
    }

    public void recordSuccess(long userId, long totpStep) {
        jdbc.update("""
                update app_users set failed_attempts = 0, locked_until = null,
                  totp_last_step = ?, last_login_at = now() where id = ?""", totpStep, userId);
    }

    public void enrollTotp(long userId, String base32Secret) {
        jdbc.update("update app_users set totp_secret_encrypted = ? where id = ?",
                cipher.encrypt(base32Secret), userId);
    }

    public String totpSecret(User user) {
        return cipher.decrypt(user.totpSecretEncrypted());
    }

    public long count() {
        return jdbc.queryForObject("select count(*) from app_users", Long.class);
    }

    public void create(String username, String rawPassword) {
        jdbc.update("insert into app_users (username, password_hash) values (?, ?)",
                username, encoder.encode(rawPassword));
    }

    public Optional<User> findByUsername(String username) {
        return jdbc.query("select * from app_users where username = ?", UserAccounts::map, username)
                .stream().findFirst();
    }

    public Optional<User> findById(long id) {
        return jdbc.query("select * from app_users where id = ?", UserAccounts::map, id).stream().findFirst();
    }

    private static User map(ResultSet rs, int row) throws SQLException {
        Timestamp locked = rs.getTimestamp("locked_until");
        long lastStep = rs.getLong("totp_last_step");
        if (rs.wasNull()) {
            lastStep = -1;
        }
        return new User(rs.getLong("id"), rs.getString("username"), rs.getString("password_hash"),
                rs.getString("totp_secret_encrypted"), lastStep,
                locked == null ? null : locked.toInstant());
    }
}
