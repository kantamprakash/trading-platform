package in.trading.backend.config;

import java.math.BigDecimal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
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
        @NotNull @Valid Risk risk,
        @NotNull Kite kite,
        @NotNull @Valid Security security) {

    /**
     * App login and secret storage.
     *
     * @param encryptionKey base64 32-byte AES key; encrypts the Kite token and TOTP secret at rest
     * @param adminUsername username created on first start when no user exists
     * @param adminPassword password for that first user (min 12 chars); remove from .env afterwards
     */
    public record Security(@NotBlank String encryptionKey, String adminUsername, String adminPassword) {
    }

    /**
     * Zerodha Kite Connect settings. Secrets come from environment variables only.
     *
     * @param apiKey        Kite app API key (blank = not configured yet)
     * @param apiSecret     Kite app API secret
     * @param baseUrl       Kite REST API base URL
     * @param loginUrl      Kite login page
     * @param postLoginRedirect where the browser goes after the login callback
     */
    public record Kite(String apiKey, String apiSecret,
                       @NotNull String baseUrl, @NotNull String loginUrl,
                       @NotNull String postLoginRedirect) {

        public boolean configured() {
            return notBlank(apiKey) && notBlank(apiSecret);
        }

        private static boolean notBlank(String s) {
            return s != null && !s.isBlank();
        }
    }

    public enum TradingMode { PAPER, LIVE }

    public record Risk(
            @Positive BigDecimal capital,
            @Positive @DecimalMax("100") BigDecimal maxRiskPerTradePct,
            @Positive @DecimalMax("100") BigDecimal maxPositionPct,
            @Min(1) int maxOpenPositions,
            @Positive @DecimalMax("100") BigDecimal maxTotalOpenRiskPct) {
    }
}
