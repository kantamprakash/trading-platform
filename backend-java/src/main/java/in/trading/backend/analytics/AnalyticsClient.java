package in.trading.backend.analytics;

import java.time.Duration;

import in.trading.backend.config.TradingProperties;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** HTTP client for the Python analytics service. */
@Component
public class AnalyticsClient {

    private final RestClient client;

    public AnalyticsClient(TradingProperties properties) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.client = RestClient.builder()
                .baseUrl(properties.analyticsUrl())
                .requestFactory(factory)
                .build();
    }

    public boolean isUp() {
        try {
            client.get().uri("/health").retrieve().toBodilessEntity();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
