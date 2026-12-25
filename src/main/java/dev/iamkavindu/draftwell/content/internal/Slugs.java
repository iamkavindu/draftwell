package dev.iamkavindu.draftwell.content.internal;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** The part of a post's public address: {@code a-z}, {@code 0-9} and single hyphens. */
final class Slugs {

    static final int MAX = 80;

    private static final Pattern VALID = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    /** Latin letters that Unicode does not split into a letter and an accent. */
    private static final Map<String, String> LETTERS =
            Map.of("ı", "i", "ß", "ss", "æ", "ae", "œ", "oe", "ø", "o", "đ", "d", "ð", "d", "ł", "l", "þ", "th");

    private Slugs() {}

    static boolean isValid(String slug) {
        return slug.length() <= MAX && VALID.matcher(slug).matches();
    }

    /**
     * A free slug made from the title, with {@code -2}, {@code -3} and so on if needed. Empty if the
     * title has no Latin letters or digits.
     */
    static String suggest(String title, Predicate<String> taken) {
        String base = fromTitle(title);
        if (base.isEmpty()) {
            return "";
        }
        String slug = shorten(base, MAX);
        for (int n = 2; taken.test(slug); n++) {
            String suffix = "-" + n;
            slug = shorten(base, MAX - suffix.length()) + suffix;
        }
        return slug;
    }

    private static String fromTitle(String title) {
        String text = title.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> letter : LETTERS.entrySet()) {
            text = text.replace(letter.getKey(), letter.getValue());
        }
        return Normalizer.normalize(text, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}|['’]", "")
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-|-$", "");
    }

    private static String shorten(String slug, int max) {
        return slug.length() <= max ? slug : slug.substring(0, max).replaceAll("-$", "");
    }
}
