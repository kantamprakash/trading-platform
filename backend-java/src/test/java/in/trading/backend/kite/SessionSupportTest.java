package in.trading.backend.kite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Base64;

import in.trading.backend.security.TokenCipher;

import org.junit.jupiter.api.Test;

class SessionSupportTest {

    private static String newKey() {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        return Base64.getEncoder().encodeToString(k);
    }

    @Test
    void cipherRoundTripsAndUsesFreshIv() {
        var cipher = new TokenCipher(newKey());
        String a = cipher.encrypt("access-token");
        String b = cipher.encrypt("access-token");
        assertThat(a).isNotEqualTo(b).doesNotContain("access-token");
        assertThat(cipher.decrypt(a)).isEqualTo("access-token");
    }

    @Test
    void cipherRejectsWrongKey() {
        String encrypted = new TokenCipher(newKey()).encrypt("x");
        assertThatThrownBy(() -> new TokenCipher(newKey()).decrypt(encrypted))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cipherRejectsShortKey() {
        assertThatThrownBy(() -> new TokenCipher(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Instant ist(String localDateTime) {
        return ZonedDateTime.parse(localDateTime + "+05:30[Asia/Kolkata]").toInstant();
    }

    @Test
    void loginDuringDayExpiresNextMorning() {
        assertThat(BrokerSessionService.nextExpiry(ist("2026-11-27T08:30:00")))
                .isEqualTo(ist("2026-11-28T06:00:00"));
    }

    @Test
    void loginBeforeSixExpiresSameMorning() {
        assertThat(BrokerSessionService.nextExpiry(ist("2026-11-27T05:00:00")))
                .isEqualTo(ist("2026-11-27T06:00:00"));
    }
}
