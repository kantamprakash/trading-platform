package in.trading.backend.api;

import java.math.BigDecimal;

import in.trading.backend.analytics.AnalyticsClient;
import in.trading.backend.config.TradingProperties;
import in.trading.backend.risk.PositionSizer;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class StatusController {

    private final TradingProperties properties;
    private final JdbcTemplate jdbc;
    private final AnalyticsClient analytics;
    private final PositionSizer sizer;

    public StatusController(TradingProperties properties, JdbcTemplate jdbc,
                            AnalyticsClient analytics, PositionSizer sizer) {
        this.properties = properties;
        this.jdbc = jdbc;
        this.analytics = analytics;
        this.sizer = sizer;
    }

    public record Status(String mode, int paperTradingDays, boolean database, boolean analytics) {
    }

    @GetMapping("/status")
    public Status status() {
        return new Status(properties.mode().name(), properties.paperTradingDays(),
                databaseUp(), analytics.isUp());
    }

    @GetMapping("/settings/risk")
    public TradingProperties.Risk riskSettings() {
        return properties.risk();
    }

    /** Preview sizing for a trade idea, assuming no open positions and full capital free. */
    @GetMapping("/risk/size")
    public PositionSizer.SizingResult previewSize(@RequestParam BigDecimal entry,
                                                  @RequestParam BigDecimal stop) {
        return sizer.size(entry, stop, 0, BigDecimal.ZERO, properties.risk().capital());
    }

    private boolean databaseUp() {
        try {
            jdbc.queryForObject("select 1", Integer.class);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
