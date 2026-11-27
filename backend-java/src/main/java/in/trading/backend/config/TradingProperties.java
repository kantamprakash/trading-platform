package in.trading.backend.config;

import java.math.BigDecimal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "trading")
public record TradingProperties(
        @NotNull TradingMode mode,
        @Min(1) int paperTradingDays,
        @NotNull String analyticsUrl,
        @NotNull @Valid Risk risk) {

    public enum TradingMode { PAPER, LIVE }

    public record Risk(
            @Positive BigDecimal capital,
            @Positive @DecimalMax("100") BigDecimal maxRiskPerTradePct,
            @Positive @DecimalMax("100") BigDecimal maxPositionPct,
            @Min(1) int maxOpenPositions,
            @Positive @DecimalMax("100") BigDecimal maxTotalOpenRiskPct) {
    }
}
