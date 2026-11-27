package in.trading.backend.security;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import in.trading.backend.audit.AuditLog;
import in.trading.backend.security.UserAccounts.Outcome;
import in.trading.backend.security.UserAccounts.User;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Two-step sign-in: password, then a 6-digit authenticator code. On the very
 * first sign-in the user enrols an authenticator app before getting in.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    static final String ISSUER = "Swing Trader";
    private static final String PENDING_USER = "auth.pendingUserId";
    private static final String PENDING_AT = "auth.pendingAt";
    private static final String PENDING_SECRET = "auth.pendingTotpSecret";
    private static final Duration PENDING_TTL = Duration.ofMinutes(5);

    private final UserAccounts users;
    private final SecurityContextRepository contextRepository;
    private final AuditLog audit;

    public AuthController(UserAccounts users, SecurityContextRepository contextRepository, AuditLog audit) {
        this.users = users;
        this.contextRepository = contextRepository;
        this.audit = audit;
    }

    public record LoginRequest(@NotBlank @Size(max = 64) String username, @NotBlank @Size(max = 200) String password) {
    }

    public record CodeRequest(@NotBlank @Size(max = 10) String code) {
    }

    public record Me(boolean authenticated, String username) {
    }

    /** Also issues the XSRF-TOKEN cookie the SPA needs for POST requests. */
    @GetMapping("/me")
    public Me me(Authentication authentication, CsrfToken csrf) {
        csrf.getToken();
        boolean signedIn = authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
        return new Me(signedIn, signedIn ? authentication.getName() : null);
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        var result = users.checkPassword(req.username(), req.password());
        String ip = http.getRemoteAddr();
        if (result.outcome() == Outcome.LOCKED) {
            audit.record(req.username(), "LOGIN_LOCKED", Map.of("ip", ip));
            return locked();
        }
        if (result.outcome() == Outcome.INVALID) {
            audit.record(req.username(), "LOGIN_FAILED", Map.of("ip", ip, "step", "password"));
            return error(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Wrong username or password");
        }

        User user = result.user();
        HttpSession session = http.getSession(true);
        http.changeSessionId();
        session.setAttribute(PENDING_USER, user.id());
        session.setAttribute(PENDING_AT, Instant.now());
        session.removeAttribute(PENDING_SECRET);
        return ResponseEntity.ok(Map.of("next", user.totpEnrolled() ? "TOTP" : "ENROLL"));
    }

    /** First sign-in only: creates a secret for the authenticator app (shown as a QR code). */
    @PostMapping("/totp/setup")
    public ResponseEntity<Map<String, Object>> setup(HttpServletRequest http) {
        User user = pendingUser(http);
        if (user == null) {
            return error(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "Sign in with your password first");
        }
        if (user.totpEnrolled()) {
            return error(HttpStatus.CONFLICT, "ALREADY_ENROLLED", "Authenticator already set up");
        }
        String secret = Totp.newSecret();
        http.getSession().setAttribute(PENDING_SECRET, secret);
        return ResponseEntity.ok(Map.of(
                "secret", secret,
                "otpauthUri", Totp.otpauthUri(ISSUER, user.username(), secret)));
    }

    @PostMapping("/totp/verify")
    public ResponseEntity<Map<String, Object>> verify(@Valid @RequestBody CodeRequest req,
                                                      HttpServletRequest http, HttpServletResponse response) {
        User user = pendingUser(http);
        if (user == null) {
            return error(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "Sign in with your password first");
        }
        if (user.locked(Instant.now())) {
            return locked();
        }
        HttpSession session = http.getSession();
        boolean enrolling = !user.totpEnrolled();
        String secret = enrolling ? (String) session.getAttribute(PENDING_SECRET) : users.totpSecret(user);
        if (secret == null) {
            return error(HttpStatus.BAD_REQUEST, "SETUP_REQUIRED", "Start authenticator setup first");
        }

        OptionalLong step = Totp.verify(secret, req.code().trim(), Instant.now(), user.totpLastStep());
        if (step.isEmpty()) {
            boolean nowLocked = users.recordFailure(user.id());
            audit.record(user.username(), "LOGIN_FAILED", Map.of("ip", http.getRemoteAddr(), "step", "totp"));
            return nowLocked ? locked() : error(HttpStatus.UNAUTHORIZED, "INVALID_CODE", "Wrong or expired code");
        }

        if (enrolling) {
            users.enrollTotp(user.id(), secret);
            audit.record(user.username(), "TOTP_ENROLLED", Map.of());
        }
        users.recordSuccess(user.id(), step.getAsLong());
        signIn(user, http, response);
        audit.record(user.username(), "LOGIN_SUCCESS", Map.of("ip", http.getRemoteAddr()));
        return ResponseEntity.ok(Map.of("authenticated", true, "username", user.username()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest http, Authentication authentication) {
        if (authentication != null) {
            audit.record(authentication.getName(), "LOGOUT", Map.of());
        }
        HttpSession session = http.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().build();
    }

    private User pendingUser(HttpServletRequest http) {
        HttpSession session = http.getSession(false);
        if (session == null) {
            return null;
        }
        Long id = (Long) session.getAttribute(PENDING_USER);
        Instant at = (Instant) session.getAttribute(PENDING_AT);
        if (id == null || at == null || Instant.now().isAfter(at.plus(PENDING_TTL))) {
            return null;
        }
        return users.findById(id).orElse(null);
    }

    private void signIn(User user, HttpServletRequest http, HttpServletResponse response) {
        HttpSession session = http.getSession();
        session.removeAttribute(PENDING_USER);
        session.removeAttribute(PENDING_AT);
        session.removeAttribute(PENDING_SECRET);
        http.changeSessionId();

        var auth = UsernamePasswordAuthenticationToken.authenticated(
                user.username(), null, List.of(new SimpleGrantedAuthority("ROLE_OWNER")));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, http, response);
    }

    private static ResponseEntity<Map<String, Object>> locked() {
        return error(HttpStatus.LOCKED, "LOCKED",
                "Too many failed attempts. Try again in " + UserAccounts.LOCK_MINUTES + " minutes.");
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of("error", code, "message", message));
    }
}
