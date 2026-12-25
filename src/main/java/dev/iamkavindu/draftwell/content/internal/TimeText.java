package dev.iamkavindu.draftwell.content.internal;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Server-side fallback text for times. The browser script shows them in the reader's zone. */
final class TimeText {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    private TimeText() {}

    static String dateTime(Instant instant) {
        return DATE_TIME.format(instant);
    }

    static String time(Instant instant) {
        return TIME.format(instant);
    }
}
