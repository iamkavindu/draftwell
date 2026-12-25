package dev.iamkavindu.draftwell.content.internal;

import java.time.Instant;
import java.util.UUID;

/** One row of the post list. Leaves out the body, which can be large. */
public record PostSummary(UUID id, String title, String status, Instant updatedAt, Instant republishedAt) {

    public String displayTitle() {
        return title.isBlank() ? "Untitled" : title;
    }

    /** See {@link PostStatus#label}. */
    public String statusLabel() {
        return PostStatus.label(status, updatedAt, republishedAt);
    }

    public String updatedAtIso() {
        return updatedAt.toString();
    }

    /** Shown until the browser script swaps in the reader's own time zone. */
    public String updatedAtText() {
        return TimeText.dateTime(updatedAt);
    }
}
