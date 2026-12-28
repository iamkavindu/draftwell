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
                hasChanges(updatedAt, republishedAt) ? "Published, with changes not yet public" : "Published";
            case UNPUBLISHED -> "Unpublished";
            default -> "Draft";
        };
    }

    /** True if the post was edited after its public copy was written. */
    static boolean hasChanges(Instant updatedAt, Instant republishedAt) {
        return republishedAt != null && updatedAt.isAfter(republishedAt);
    }
}
