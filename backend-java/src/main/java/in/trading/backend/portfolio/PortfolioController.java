package in.trading.backend.portfolio;

import java.util.List;
import java.util.Map;

import in.trading.backend.kite.BrokerSessionService;
import in.trading.backend.kite.BrokerSessionService.ActiveSession;
import in.trading.backend.kite.KiteClient;
import in.trading.backend.kite.KiteDtos.EquityMargin;
import in.trading.backend.kite.KiteDtos.Holding;
import in.trading.backend.kite.KiteDtos.Positions;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only view of the Zerodha account. No order placement here.
 * 409 = Zerodha not connected today (401 is reserved for "not signed in to the app").
 */
@RestController
@RequestMapping("/api/portfolio")
public class PortfolioController {

    private final BrokerSessionService sessions;
    private final KiteClient kite;

    public PortfolioController(BrokerSessionService sessions, KiteClient kite) {
        this.sessions = sessions;
        this.kite = kite;
    }

    @GetMapping("/holdings")
    public List<Holding> holdings() {
        return kite.holdings(session().accessToken());
    }

    @GetMapping("/positions")
    public Positions positions() {
        return kite.positions(session().accessToken());
    }

    @GetMapping("/funds")
    public EquityMargin funds() {
        return kite.equityMargin(session().accessToken());
    }

    private ActiveSession session() {
        return sessions.current().orElseThrow(NotConnectedException::new);
    }

    static class NotConnectedException extends RuntimeException {
    }

    @ExceptionHandler(NotConnectedException.class)
    ResponseEntity<Map<String, String>> notConnected() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "NOT_CONNECTED"));
    }

    @ExceptionHandler(KiteClient.KiteAuthException.class)
    ResponseEntity<Map<String, String>> expired() {
        sessions.markExpired();
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "SESSION_EXPIRED"));
    }

    @ExceptionHandler(KiteClient.KiteException.class)
    ResponseEntity<Map<String, String>> kiteError(KiteClient.KiteException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", "KITE_ERROR", "message", e.getMessage()));
    }
}
