package dev.iamkavindu.draftwell.content.internal;

import java.time.Instant;
import java.util.UUID;

/** One row of the post list. Leaves out the body, which can be large. */
public record PostSummary(UUID id, String title, String status, Instant updatedAt) {

  public String displayTitle() {
    return title.isBlank() ? "Untitled" : title;
  }

  /** "Draft", "Published" or "Unpublished". */
  public String statusLabel() {
    return status.charAt(0) + status.substring(1).toLowerCase();
  }

  public String updatedAtIso() {
    return updatedAt.toString();
  }

  /** Shown until the browser script swaps in the reader's own time zone. */
  public String updatedAtText() {
    return TimeText.dateTime(updatedAt);
  }
}
