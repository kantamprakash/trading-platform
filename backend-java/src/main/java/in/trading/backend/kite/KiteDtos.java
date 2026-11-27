package in.trading.backend.kite;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Kite Connect response shapes. Kite sends snake_case; {@link JsonAlias} reads it,
 * while our own API serialises the camelCase record names.
 */
public final class KiteDtos {

    private KiteDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Envelope<T>(String status, T data, String message,
                              @JsonAlias("error_type") String errorType) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SessionData(@JsonAlias("user_id") String userId,
                              @JsonAlias("user_name") String userName,
                              @JsonAlias("access_token") String accessToken) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Holding(String tradingsymbol,
                          String exchange,
                          String isin,
                          int quantity,
                          @JsonAlias("t1_quantity") int t1Quantity,
                          @JsonAlias("average_price") BigDecimal averagePrice,
                          @JsonAlias("last_price") BigDecimal lastPrice,
                          @JsonAlias("close_price") BigDecimal closePrice,
                          BigDecimal pnl,
                          @JsonAlias("day_change") BigDecimal dayChange,
                          @JsonAlias("day_change_percentage") BigDecimal dayChangePercentage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Position(String tradingsymbol,
                           String exchange,
                           String product,
                           int quantity,
                           @JsonAlias("average_price") BigDecimal averagePrice,
                           @JsonAlias("last_price") BigDecimal lastPrice,
                           BigDecimal pnl) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Positions(List<Position> net, List<Position> day) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EquityMargin(BigDecimal net, Available available, Utilised utilised) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Available(BigDecimal cash,
                            @JsonAlias("live_balance") BigDecimal liveBalance,
                            @JsonAlias("opening_balance") BigDecimal openingBalance,
                            BigDecimal collateral) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Utilised(BigDecimal debits) {
    }
}
