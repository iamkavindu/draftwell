package dev.iamkavindu.draftwell.identity.internal;

import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Subjects allowed to sign in, per provider (the client registration id). A provider with an empty
 * or missing list allows nobody.
 */
@ConfigurationProperties("draftwell.auth")
record AllowedSubjects(Map<String, List<String>> allowedSubjects) {

    AllowedSubjects {
        allowedSubjects = allowedSubjects == null ? Map.of() : Map.copyOf(allowedSubjects);
    }

    boolean isAllowed(String provider, String subject) {
        return subject != null
                && !subject.isBlank()
                && allowedSubjects.getOrDefault(provider, List.of()).stream()
                        .map(String::trim)
                        .anyMatch(subject::equals);
    }
}
