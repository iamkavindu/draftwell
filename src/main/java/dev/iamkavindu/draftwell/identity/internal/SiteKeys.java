package dev.iamkavindu.draftwell.identity.internal;

import java.security.SecureRandom;
import java.util.Base64;

/** Generates site keys: 256 random bits, URL-safe, no padding. */
final class SiteKeys {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int BYTES = 32;

    private SiteKeys() {}

    static String generate() {
        byte[] bytes = new byte[BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
