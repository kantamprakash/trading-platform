package in.trading.backend.risk;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import in.trading.backend.config.TradingProperties;

import org.junit.jupiter.api.Test;

class PositionSizerTest {

    // ₹25,000 capital, 5% per trade, 40% position cap, 3 positions, 12% total risk
    private final PositionSizer sizer = new PositionSizer(new TradingProperties.Risk(
            bd(25000), bd(5), bd(40), 3, bd(12)));

    private static BigDecimal bd(double v) {
        return BigDecimal.valueOf(v);
    }

    @Test
    void positionCapBindsBeforeRiskLimit() {
        // entry 500, stop 460 (8%): risk allows 31 shares, 40% cap (₹10,000) allows 20
        var r = sizer.size(bd(500), bd(460), 0, BigDecimal.ZERO, bd(25000));
        assertThat(r.accepted()).isTrue();
        assertThat(r.quantity()).isEqualTo(20);
        assertThat(r.riskAmount()).isEqualByComparingTo("800");
    }

    @Test
    void riskLimitBindsForWideStop() {
        // entry 100, stop 80 (20%): risk ₹1,250 / 20 = 62 shares; cap allows 100
        var r = sizer.size(bd(100), bd(80), 0, BigDecimal.ZERO, bd(25000));
        assertThat(r.quantity()).isEqualTo(62);
    }

    @Test
    void remainingTotalRiskShrinksTradeRisk() {
        // total risk cap ₹3,000, already ₹2,500 open → only ₹500 left; 500/20 = 25 shares
        var r = sizer.size(bd(100), bd(80), 2, bd(2500), bd(25000));
        assertThat(r.quantity()).isEqualTo(25);
    }

    @Test
    void rejectsWhenMaxPositionsHeld() {
        var r = sizer.size(bd(100), bd(90), 3, BigDecimal.ZERO, bd(25000));
        assertThat(r.accepted()).isFalse();
    }

    @Test
    void rejectsStockPricedAboveCap() {
        var r = sizer.size(bd(12000), bd(11000), 0, BigDecimal.ZERO, bd(25000));
        assertThat(r.accepted()).isFalse();
        assertThat(r.reason()).contains("position cap");
    }

    @Test
    void rejectsStopAboveEntry() {
        assertThat(sizer.size(bd(100), bd(105), 0, BigDecimal.ZERO, bd(25000)).accepted()).isFalse();
    }

    @Test
    void limitedByAvailableCash() {
        var r = sizer.size(bd(100), bd(95), 0, BigDecimal.ZERO, bd(3000));
        assertThat(r.quantity()).isEqualTo(30);
    }
}
