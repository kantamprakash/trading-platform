package in.trading.backend.risk;

import java.math.BigDecimal;
import java.math.RoundingMode;

import in.trading.backend.config.TradingProperties;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Works out how many shares to buy for a long swing trade so that every
 * configured limit holds: risk per trade, position size, open-position count,
 * total open risk, and available cash. The smallest allowed quantity wins.
 */
@Component
public class PositionSizer {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final TradingProperties.Risk limits;

    @Autowired
    public PositionSizer(TradingProperties properties) {
        this.limits = properties.risk();
    }

    PositionSizer(TradingProperties.Risk limits) {
        this.limits = limits;
    }

    /**
     * @param entryPrice     planned buy price
     * @param stopPrice      stop-loss price (must be below entry)
     * @param openPositions  number of positions currently held
     * @param openRisk       sum of (entry - stop) * qty across open positions
     * @param availableCash  cash free to deploy
     */
    public SizingResult size(BigDecimal entryPrice, BigDecimal stopPrice,
                             int openPositions, BigDecimal openRisk, BigDecimal availableCash) {
        if (entryPrice.signum() <= 0 || stopPrice.signum() <= 0) {
            return SizingResult.rejected("Prices must be positive");
        }
        if (stopPrice.compareTo(entryPrice) >= 0) {
            return SizingResult.rejected("Stop-loss must be below entry price");
        }
        if (openPositions >= limits.maxOpenPositions()) {
            return SizingResult.rejected("Already holding the maximum of "
                    + limits.maxOpenPositions() + " positions");
        }

        BigDecimal capital = limits.capital();
        BigDecimal maxTradeRisk = pct(capital, limits.maxRiskPerTradePct());
        BigDecimal remainingTotalRisk = pct(capital, limits.maxTotalOpenRiskPct()).subtract(openRisk);
        BigDecimal allowedRisk = maxTradeRisk.min(remainingTotalRisk);
        if (allowedRisk.signum() <= 0) {
            return SizingResult.rejected("Total open risk limit already used up");
        }

        BigDecimal riskPerShare = entryPrice.subtract(stopPrice);
        BigDecimal maxPositionValue = pct(capital, limits.maxPositionPct()).min(availableCash);

        long qtyByRisk = floorDiv(allowedRisk, riskPerShare);
        long qtyByPosition = floorDiv(maxPositionValue, entryPrice);
        long quantity = Math.min(qtyByRisk, qtyByPosition);

        if (quantity < 1) {
            return SizingResult.rejected(qtyByPosition < 1
                    ? "One share costs more than the position cap or available cash"
                    : "Stop-loss is too wide for the allowed risk");
        }

        BigDecimal qty = BigDecimal.valueOf(quantity);
        return SizingResult.accepted(quantity, entryPrice.multiply(qty), riskPerShare.multiply(qty));
    }

    private static BigDecimal pct(BigDecimal value, BigDecimal percent) {
        return value.multiply(percent).divide(HUNDRED, 2, RoundingMode.DOWN);
    }

    private static long floorDiv(BigDecimal amount, BigDecimal per) {
        return amount.divide(per, 0, RoundingMode.FLOOR).longValueExact();
    }

    public record SizingResult(boolean accepted, long quantity, BigDecimal positionValue,
                               BigDecimal riskAmount, String reason) {

        static SizingResult accepted(long quantity, BigDecimal positionValue, BigDecimal riskAmount) {
            return new SizingResult(true, quantity, positionValue, riskAmount, null);
        }

        static SizingResult rejected(String reason) {
            return new SizingResult(false, 0, BigDecimal.ZERO, BigDecimal.ZERO, reason);
        }
    }
}
