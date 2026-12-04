package com.sonorune.app.ui.recentlyplayed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;

class RelativeTimeFormatterTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    /** Friday, 4 December 2026, 15:00 in Berlin. */
    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 4, 15, 0, 0, 0, BERLIN);

    private final RelativeTimeFormatter formatter = at(NOW);

    @Test
    void callsTheLastMinuteJustNow() {
        assertThat(formatter.format(ago(Duration.ZERO))).isEqualTo("just now");
        assertThat(formatter.format(ago(Duration.ofSeconds(59)))).isEqualTo("just now");
    }

    @Test
    void callsATimeInTheFutureJustNow() {
        assertThat(formatter.format(NOW.plusSeconds(30).toInstant())).isEqualTo("just now");
    }

    @Test
    void countsMinutesWithinTheLastHour() {
        assertThat(formatter.format(ago(Duration.ofMinutes(1)))).isEqualTo("1 min ago");
        assertThat(formatter.format(ago(Duration.ofMinutes(59).plusSeconds(59))))
                .isEqualTo("59 min ago");
    }

    @Test
    void countsHoursEarlierToday() {
        assertThat(formatter.format(ago(Duration.ofHours(1)))).isEqualTo("1 h ago");
        assertThat(formatter.format(ago(Duration.ofHours(2).plusMinutes(59)))).isEqualTo("2 h ago");
        assertThat(formatter.format(NOW.withHour(0).toInstant())).isEqualTo("15 h ago");
    }

    @Test
    void showsYesterdayWithTheTimeOfDay() {
        assertThat(formatter.format(NOW.minusDays(1).withHour(21).withMinute(14).toInstant()))
                .isEqualTo("Yesterday 21:14");
    }

    @Test
    void countsMinutesAcrossMidnightButNotHours() {
        RelativeTimeFormatter justAfterMidnight = at(NOW.withHour(0).withMinute(30));
        Instant tenToMidnight = NOW.minusDays(1).withHour(23).withMinute(50).toInstant();
        Instant tenPastEleven = NOW.minusDays(1).withHour(23).withMinute(10).toInstant();

        assertThat(justAfterMidnight.format(tenToMidnight)).isEqualTo("40 min ago");
        assertThat(justAfterMidnight.format(tenPastEleven)).isEqualTo("Yesterday 23:10");
    }

    @Test
    void showsTheDateEarlierThisYear() {
        assertThat(formatter.format(NOW.withDayOfMonth(1).toInstant())).isEqualTo("Dec 1");
        assertThat(formatter.format(NOW.withMonth(1).withDayOfMonth(1).withHour(0).toInstant()))
                .isEqualTo("Jan 1");
    }

    @Test
    void addsTheYearForEarlierYears() {
        assertThat(formatter.format(NOW.minusYears(1).withDayOfMonth(1).toInstant()))
                .isEqualTo("Dec 1, 2025");
    }

    @Test
    void decidesTodayInTheClocksTimeZone() {
        // 23:30 UTC on Dec 3 is already 00:30 on Dec 4 in Berlin: today, not yesterday.
        Instant lateUtc = ZonedDateTime.of(2026, 12, 3, 23, 30, 0, 0, ZoneId.of("UTC")).toInstant();

        assertThat(formatter.format(lateUtc)).isEqualTo("14 h ago");
    }

    @Test
    void rejectsMissingArguments() {
        assertThatThrownBy(() -> new RelativeTimeFormatter(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> formatter.format(null)).isInstanceOf(NullPointerException.class);
    }

    private static Instant ago(Duration age) {
        return NOW.toInstant().minus(age);
    }

    private static RelativeTimeFormatter at(ZonedDateTime now) {
        return new RelativeTimeFormatter(Clock.fixed(now.toInstant(), now.getZone()));
    }
}
