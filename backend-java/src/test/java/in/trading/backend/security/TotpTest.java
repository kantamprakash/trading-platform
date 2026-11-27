package in.trading.backend.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TotpTest {

    // RFC 6238 Appendix B, SHA1 seed
    private static final byte[] RFC_KEY = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @ParameterizedTest
    @CsvSource({
            "59, 94287082",
            "1111111109, 07081804",
            "1111111111, 14050471",
            "1234567890, 89005924",
            "2000000000, 69279037",
    })
    void matchesRfc6238Vectors(long time, String expected) {
        assertThat(Totp.code(RFC_KEY, time / 30, 8)).isEqualTo(expected);
    }

    @Test
    void base32RoundTrip() {
        assertThat(Totp.base32Encode(RFC_KEY)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        assertThat(Totp.base32Decode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")).isEqualTo(RFC_KEY);
    }

    @Test
    void acceptsCurrentAndAdjacentStepOnly() {
        String secret = Totp.newSecret();
        Instant now = Instant.parse("2026-11-27T10:00:15Z");
        long step = now.getEpochSecond() / 30;

        assertThat(Totp.verify(secret, Totp.currentCode(secret, now), now, -1)).hasValue(step);
        assertThat(Totp.verify(secret, Totp.currentCode(secret, now.minusSeconds(30)), now, -1)).hasValue(step - 1);
        assertThat(Totp.verify(secret, Totp.currentCode(secret, now.minusSeconds(90)), now, -1)).isEmpty();
    }

    @Test
    void refusesReusedCode() {
        String secret = Totp.newSecret();
        Instant now = Instant.parse("2026-11-27T10:00:15Z");
        long step = now.getEpochSecond() / 30;
        assertThat(Totp.verify(secret, Totp.currentCode(secret, now), now, step)).isEmpty();
    }

    @Test
    void refusesMalformedCodes() {
        String secret = Totp.newSecret();
        Instant now = Instant.now();
        assertThat(Totp.verify(secret, "12345", now, -1)).isEmpty();
        assertThat(Totp.verify(secret, "abcdef", now, -1)).isEmpty();
        assertThat(Totp.verify(secret, null, now, -1)).isEmpty();
    }

    @Test
    void otpauthUriHasIssuerAndSecret() {
        assertThat(Totp.otpauthUri("Swing Trader", "prakash", "ABC"))
                .isEqualTo("otpauth://totp/Swing%20Trader%3Aprakash?secret=ABC&issuer=Swing%20Trader"
                        + "&algorithm=SHA1&digits=6&period=30");
    }
}
