package dev.iamkavindu.draftwell.content.internal;

import java.time.Instant;

/** The status text shown in the list and the editor. */
final class PostStatus {

    static final String PUBLISHED = "PUBLISHED";
    static final String UNPUBLISHED = "UNPUBLISHED";

    private PostStatus() {}

    /**
     * @param republishedAt when the public copy was written, or null if there is none
     */
    static String label(String status, Instant updatedAt, Instant republishedAt) {
        return switch (status) {
            case PUBLISHED ->
                republishedAt != null && updatedAt.isAfter(republishedAt)
                        ? "Published, with changes not yet public"
                        : "Published";
            case UNPUBLISHED -> "Unpublished";
            default -> "Draft";
        };
    }
}
