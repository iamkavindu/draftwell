package dev.iamkavindu.draftwell.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SiteKeysTests {

    @Test
    void keysAreAtLeast128BitsAndUrlSafe() {
        String key = SiteKeys.generate();

        assertThat(key).matches("[A-Za-z0-9_-]+");
        assertThat(Base64.getUrlDecoder().decode(key).length * 8).isGreaterThanOrEqualTo(128);
    }

    @Test
    void keysDoNotRepeat() {
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            keys.add(SiteKeys.generate());
        }

        assertThat(keys).hasSize(1000);
    }
}
