package dev.iamkavindu.draftwell.content.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class SlugsTests {

    private static String suggest(String title, String... taken) {
        return Slugs.suggest(title, Set.of(taken)::contains);
    }

    @Test
    void accentsAndSymbols() {
        assertThat(suggest("Crème brûlée à la Straße")).isEqualTo("creme-brulee-a-la-strasse");
        assertThat(suggest("Kız Kulesi, İstanbul")).isEqualTo("kiz-kulesi-istanbul");
        assertThat(suggest("  C++ & Java: what's new?! ")).isEqualTo("c-java-whats-new");
    }

    @Test
    void aTitleWithoutLatinLettersGivesNothing() {
        assertThat(suggest("こんにちは — !!")).isEmpty();
    }

    @Test
    void aTakenSlugGetsANumberAndStaysWithinTheLimit() {
        assertThat(suggest("Hello", "hello", "hello-2")).isEqualTo("hello-3");
        String full = "a".repeat(80);
        assertThat(suggest("a".repeat(100), full)).isEqualTo("a".repeat(78) + "-2");
        assertThat(suggest("a".repeat(79) + " b")).isEqualTo("a".repeat(79));
    }

    @Test
    void validity() {
        assertThat(Slugs.isValid("a-1-b")).isTrue();
        for (String bad : new String[] {"", "A", "a--b", "-a", "a-", "a b", "é", "a".repeat(81)}) {
            assertThat(Slugs.isValid(bad)).as(bad).isFalse();
        }
    }
}
