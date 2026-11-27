package in.trading.backend.kite;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import in.trading.backend.config.TradingProperties;
import in.trading.backend.kite.KiteDtos.EquityMargin;
import in.trading.backend.kite.KiteDtos.Envelope;
import in.trading.backend.kite.KiteDtos.Holding;
import in.trading.backend.kite.KiteDtos.Positions;
import in.trading.backend.kite.KiteDtos.SessionData;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Thin client for the Kite Connect v3 REST API. This is the only class in the
 * system that talks to Zerodha.
 */
@Component
public class KiteClient {

    private final TradingProperties.Kite cfg;
    private final RestClient http;

    @Autowired
    public KiteClient(TradingProperties properties) {
        this(properties.kite(), RestClient.builder());
    }

    KiteClient(TradingProperties.Kite cfg, RestClient.Builder builder) {
        this.cfg = cfg;
        this.http = builder.baseUrl(cfg.baseUrl())
                .defaultHeader("X-Kite-Version", "3")
                .build();
    }

    /** URL of Zerodha's login page; Kite echoes {@code state} back on the callback. */
    public String loginUrl(String state) {
        String redirectParams = URLEncoder.encode("state=" + state, StandardCharsets.UTF_8);
        return cfg.loginUrl() + "?v=3&api_key=" + cfg.apiKey() + "&redirect_params=" + redirectParams;
    }

    /** Exchanges the one-time request token for the day's access token. */
    public SessionData createSession(String requestToken) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("api_key", cfg.apiKey());
        form.add("request_token", requestToken);
        form.add("checksum", checksum(cfg.apiKey(), requestToken, cfg.apiSecret()));
        return call(() -> http.post().uri("/session/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(new ParameterizedTypeReference<Envelope<SessionData>>() { }));
    }

    /** Ends the session on Zerodha's side. */
    public void invalidateSession(String accessToken) {
        call(() -> http.delete()
                .uri(u -> u.path("/session/token")
                        .queryParam("api_key", cfg.apiKey())
                        .queryParam("access_token", accessToken).build())
                .header("Authorization", auth(accessToken))
                .retrieve()
                .body(new ParameterizedTypeReference<Envelope<Boolean>>() { }));
    }

    public List<Holding> holdings(String accessToken) {
        return call(() -> http.get().uri("/portfolio/holdings")
                .header("Authorization", auth(accessToken))
                .retrieve()
                .body(new ParameterizedTypeReference<Envelope<List<Holding>>>() { }));
    }

    public Positions positions(String accessToken) {
        return call(() -> http.get().uri("/portfolio/positions")
                .header("Authorization", auth(accessToken))
                .retrieve()
                .body(new ParameterizedTypeReference<Envelope<Positions>>() { }));
    }

    public EquityMargin equityMargin(String accessToken) {
        return call(() -> http.get().uri("/user/margins/equity")
                .header("Authorization", auth(accessToken))
                .retrieve()
                .body(new ParameterizedTypeReference<Envelope<EquityMargin>>() { }));
    }

    private String auth(String accessToken) {
        return "token " + cfg.apiKey() + ":" + accessToken;
    }

    static String checksum(String apiKey, String requestToken, String apiSecret) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((apiKey + requestToken + apiSecret).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private interface KiteCall<T> {
        Envelope<T> run();
    }

    private static <T> T call(KiteCall<T> request) {
        try {
            Envelope<T> envelope = request.run();
            if (envelope == null || !"success".equals(envelope.status())) {
                throw new KiteException(envelope == null ? "Empty response from Kite" : envelope.message());
            }
            return envelope.data();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == HttpStatus.FORBIDDEN.value()) {
                throw new KiteAuthException("Zerodha session expired or invalid");
            }
            throw new KiteException("Kite API error " + e.getStatusCode().value());
        }
    }

    /** Any failure talking to Kite. */
    public static class KiteException extends RuntimeException {
        public KiteException(String message) {
            super(message);
        }
    }

    /** Kite rejected the access token; the user must log in again. */
    public static class KiteAuthException extends KiteException {
        public KiteAuthException(String message) {
            super(message);
        }
    }
}
