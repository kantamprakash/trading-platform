package in.trading.backend.kite;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import in.trading.backend.config.TradingProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/kite")
public class KiteController {

    private static final Logger log = LoggerFactory.getLogger(KiteController.class);

    private final BrokerSessionService sessions;
    private final String postLoginRedirect;

    public KiteController(BrokerSessionService sessions, TradingProperties properties) {
        this.sessions = sessions;
        this.postLoginRedirect = properties.kite().postLoginRedirect();
    }

    public record SessionInfo(boolean configured, boolean connected, String userId, Instant expiresAt) {
    }

    @GetMapping("/session")
    public SessionInfo session() {
        if (!sessions.configured()) {
            return new SessionInfo(false, false, null, null);
        }
        return sessions.current()
                .map(s -> new SessionInfo(true, true, s.userId(), s.expiresAt()))
                .orElse(new SessionInfo(true, false, null, null));
    }

    /** Browser navigates here; we redirect to Zerodha's login page. */
    @GetMapping("/login")
    public ResponseEntity<Void> login() {
        if (!sessions.configured()) {
            return redirect("error", "Kite API key or secret not set");
        }
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(sessions.beginLogin())).build();
    }

    /** Zerodha redirects here after login. Register this URL in the Kite developer console. */
    @GetMapping("/callback")
    public ResponseEntity<Void> callback(@RequestParam(name = "request_token", required = false) String requestToken,
                                         @RequestParam(required = false) String status,
                                         @RequestParam(required = false) String state) {
        if (!"success".equals(status) || requestToken == null) {
            return redirect("error", "Zerodha login was cancelled or failed");
        }
        try {
            sessions.completeLogin(requestToken, state);
            return redirect("connected", null);
        } catch (IllegalArgumentException e) {
            return redirect("error", e.getMessage());
        } catch (KiteClient.KiteException e) {
            log.warn("Kite session exchange failed: {}", e.getMessage());
            return redirect("error", "Zerodha rejected the login: " + e.getMessage());
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        sessions.logout();
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<Void> redirect(String result, String reason) {
        String target = postLoginRedirect + "?kite=" + result
                + (reason == null ? "" : "&reason=" + URLEncoder.encode(reason, StandardCharsets.UTF_8));
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(target)).build();
    }
}
