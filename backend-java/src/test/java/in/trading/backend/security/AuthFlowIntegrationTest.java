package in.trading.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** End-to-end sign-in against a real Postgres: password → authenticator → protected API. */
@SpringBootTest(properties = {
        "trading.security.encryption-key=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
        "trading.security.admin-username=owner",
        "trading.security.admin-password=correct-horse-battery",
        "trading.analytics-url=http://127.0.0.1:1",
})
@AutoConfigureMockMvc
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthFlowIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void resetUser() {
        jdbc.update("""
                update app_users set totp_secret_encrypted = null, totp_last_step = null,
                  failed_attempts = 0, locked_until = null""");
    }

    private static String loginJson(String password) {
        return "{\"username\":\"owner\",\"password\":\"" + password + "\"}";
    }

    private static String codeJson(String code) {
        return "{\"code\":\"" + code + "\"}";
    }

    @Test
    void apiIsLockedWithoutSignIn() throws Exception {
        mvc.perform(get("/api/status")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/portfolio/holdings")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/kite/login")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    // Runs first: the csrf() test post-processor swaps the filter's token repository
    // for the rest of the context, after which the real cookie is no longer written.
    @Test
    @Order(1)
    void meIssuesCsrfCookie() throws Exception {
        mvc.perform(get("/api/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false))
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    void loginWithoutCsrfTokenIsRejected() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("correct-horse-battery")))
                .andExpect(status().isForbidden());
    }

    @Test
    void wrongPasswordAndUnknownUserAreRejected() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("wrong-password")))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\",\"password\":\"whatever\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void passwordAloneDoesNotGrantAccess() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/auth/login").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("correct-horse-battery")))
                .andExpect(jsonPath("$.next").value("ENROLL"));
        mvc.perform(get("/api/status").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void enrolThenSignInWithAuthenticator() throws Exception {
        // First sign-in: password, then enrol the authenticator
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/auth/login").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("correct-horse-battery")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.next").value("ENROLL"));

        String setup = mvc.perform(post("/api/auth/totp/setup").session(session).with(csrf()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String secret = JsonPath.read(setup, "$.secret");
        assertThat((String) JsonPath.read(setup, "$.otpauthUri")).startsWith("otpauth://totp/");

        mvc.perform(post("/api/auth/totp/verify").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(codeJson("000000")))
                .andExpect(status().isUnauthorized());

        String code = Totp.currentCode(secret, Instant.now());
        mvc.perform(post("/api/auth/totp/verify").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(codeJson(code)))
                .andExpect(status().isOk());

        mvc.perform(get("/api/status").session(session)).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.username").value("owner"));

        // Secret is stored encrypted, never in plain text
        String stored = jdbc.queryForObject("select totp_secret_encrypted from app_users", String.class);
        assertThat(stored).isNotEqualTo(secret).doesNotContain(secret);

        // Logout ends the session
        mvc.perform(post("/api/auth/logout").session(session).with(csrf())).andExpect(status().isNoContent());
        MockHttpSession second = new MockHttpSession();

        // Second sign-in asks for the code; the same code cannot be replayed
        mvc.perform(post("/api/auth/login").session(second).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("correct-horse-battery")))
                .andExpect(jsonPath("$.next").value("TOTP"));
        mvc.perform(post("/api/auth/totp/verify").session(second).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(codeJson(code)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/status").session(second)).andExpect(status().isUnauthorized());
    }

    @Test
    void locksAfterFiveFailures() throws Exception {
        for (int i = 0; i < UserAccounts.MAX_FAILED_ATTEMPTS - 1; i++) {
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("wrong-" + i)))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("wrong-last")))
                .andExpect(status().isLocked());
        // Even the right password is refused while locked
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("correct-horse-battery")))
                .andExpect(status().isLocked());
    }
}
