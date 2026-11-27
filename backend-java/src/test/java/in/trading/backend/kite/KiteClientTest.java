package in.trading.backend.kite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import in.trading.backend.config.TradingProperties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class KiteClientTest {

    private static final TradingProperties.Kite CFG = new TradingProperties.Kite(
            "key123", "secret456", "https://api.kite.trade",
            "https://kite.zerodha.com/connect/login", "/");

    private MockRestServiceServer server;
    private KiteClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new KiteClient(CFG, builder);
    }

    @Test
    void checksumIsSha256OfKeyTokenSecret() {
        // sha256("key123" + "req" + "secret456")
        assertThat(KiteClient.checksum("key123", "req", "secret456"))
                .isEqualTo("db2a8a212ae8f0bc8b8e839dbc3acd7031b37bfacc5a580838ceb0af8c6b7302");
    }

    @Test
    void loginUrlCarriesStateInRedirectParams() {
        assertThat(client.loginUrl("abc"))
                .isEqualTo("https://kite.zerodha.com/connect/login?v=3&api_key=key123&redirect_params=state%3Dabc");
    }

    @Test
    void createSessionPostsChecksumAndParsesToken() {
        server.expect(requestTo("https://api.kite.trade/session/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Kite-Version", "3"))
                .andExpect(content().formDataContains(java.util.Map.of(
                        "api_key", "key123",
                        "request_token", "req",
                        "checksum", KiteClient.checksum("key123", "req", "secret456"))))
                .andRespond(withSuccess("""
                        {"status":"success","data":{"user_id":"AB1234","user_name":"Test User",
                         "access_token":"tok789","extra":"ignored"}}""", MediaType.APPLICATION_JSON));

        var session = client.createSession("req");

        assertThat(session.userId()).isEqualTo("AB1234");
        assertThat(session.accessToken()).isEqualTo("tok789");
        server.verify();
    }

    @Test
    void holdingsUseTokenAuthAndParseSnakeCase() {
        server.expect(requestTo("https://api.kite.trade/portfolio/holdings"))
                .andExpect(header("Authorization", "token key123:tok789"))
                .andRespond(withSuccess("""
                        {"status":"success","data":[{"tradingsymbol":"INFY","exchange":"NSE",
                         "isin":"INE009A01021","quantity":5,"t1_quantity":0,"average_price":1500.5,
                         "last_price":1600,"close_price":1590,"pnl":497.5,"day_change":10,
                         "day_change_percentage":0.63}]}""", MediaType.APPLICATION_JSON));

        var holdings = client.holdings("tok789");

        assertThat(holdings).hasSize(1);
        assertThat(holdings.getFirst().tradingsymbol()).isEqualTo("INFY");
        assertThat(holdings.getFirst().averagePrice()).isEqualByComparingTo("1500.5");
        assertThat(holdings.getFirst().dayChangePercentage()).isEqualByComparingTo("0.63");
    }

    @Test
    void forbiddenMeansSessionExpired() {
        server.expect(requestTo("https://api.kite.trade/user/margins/equity"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"status\":\"error\",\"error_type\":\"TokenException\",\"message\":\"expired\"}"));

        assertThatThrownBy(() -> client.equityMargin("old"))
                .isInstanceOf(KiteClient.KiteAuthException.class);
    }
}
