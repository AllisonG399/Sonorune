package com.sonorune.app.ui.recentlyplayed;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

/**
 * Says when a song was played, the way ADR 0011 describes: relative while recent, then dated.
 *
 * <table>
 *   <caption>Examples</caption>
 *   <tr><td>under a minute ago, or a time slightly in the future</td><td>just now</td></tr>
 *   <tr><td>under an hour ago</td><td>3 min ago</td></tr>
 *   <tr><td>earlier today</td><td>2 h ago</td></tr>
 *   <tr><td>yesterday</td><td>Yesterday 21:14</td></tr>
 *   <tr><td>earlier this year</td><td>Dec 1</td></tr>
 *   <tr><td>before this year</td><td>Dec 1, 2025</td></tr>
 * </table>
 *
 * <p>"Today" and "yesterday" are calendar days in the clock's time zone. A time in the future
 * (clocks that disagree slightly) is shown as "just now" rather than as a negative age.
 */
public final class RelativeTimeFormatter {

    static final String JUST_NOW = "just now";

    private static final Duration ONE_MINUTE = Duration.ofMinutes(1);
    private static final Duration ONE_HOUR = Duration.ofHours(1);
    private static final DateTimeFormatter TIME_OF_DAY =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);
    private static final DateTimeFormatter DAY_AND_YEAR =
            DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);

    private final Clock clock;

    /**
     * Creates a formatter.
     *
     * @param clock tells the current time and the time zone that decides "today"
     * @throws NullPointerException if {@code clock} is null
     */
    public RelativeTimeFormatter(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Describes when a play started, relative to now.
     *
     * @param playedAt when the play started
     * @return a short text such as "3 min ago" or "Yesterday 21:14"
     * @throws NullPointerException if {@code playedAt} is null
     */
    public String format(Instant playedAt) {
        Objects.requireNonNull(playedAt, "played at must not be null");
        Instant now = clock.instant();
        Duration age = Duration.between(playedAt, now);
        if (age.compareTo(ONE_MINUTE) < 0) {
            return JUST_NOW; // includes times in the future
        }
        if (age.compareTo(ONE_HOUR) < 0) {
            return age.toMinutes() + " min ago";
        }
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        ZonedDateTime played = playedAt.atZone(clock.getZone());
        LocalDate playedOn = played.toLocalDate();
        if (playedOn.equals(today)) {
            return age.toHours() + " h ago";
        }
        if (playedOn.equals(today.minusDays(1))) {
            return "Yesterday " + TIME_OF_DAY.format(played);
        }
        if (playedOn.getYear() == today.getYear()) {
            return DAY.format(played);
        }
        return DAY_AND_YEAR.format(played);
    }
}
