package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ListeningEventTest {

    private static final ListeningEventId ID = ListeningEventId.of(1);
    private static final TrackId TRACK_ID = TrackId.of(2);
    // metadata.startTimestamp from a real "I'm not Pretty" scrobble (epoch seconds).
    private static final Instant PLAYED_AT = Instant.ofEpochSecond(1_796_318_556L);

    @Test
    void keepsAllFields() {
        ListeningEvent event =
                new ListeningEvent(ID, TRACK_ID, PLAYED_AT, Optional.of("youtube-music"));

        assertThat(event.id()).isEqualTo(ID);
        assertThat(event.trackId()).isEqualTo(TRACK_ID);
        assertThat(event.playedAt()).isEqualTo(PLAYED_AT);
        assertThat(event.source()).contains("youtube-music");
    }

    @Test
    void sourceMayBeAbsent() {
        assertThat(new ListeningEvent(ID, TRACK_ID, PLAYED_AT, Optional.empty()).source())
                .isEmpty();
    }

    @Test
    void stripsTheSource() {
        assertThat(
                        new ListeningEvent(ID, TRACK_ID, PLAYED_AT, Optional.of(" youtube-music "))
                                .source())
                .contains("youtube-music");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void treatsABlankSourceAsAbsent(String blank) {
        assertThat(new ListeningEvent(ID, TRACK_ID, PLAYED_AT, Optional.of(blank)).source())
                .isEmpty();
    }

    @Test
    void dropsFractionsOfASecond() {
        // Stored as whole epoch seconds, so the value read back from the database must match.
        Instant withMillis = PLAYED_AT.plusMillis(865);

        assertThat(new ListeningEvent(ID, TRACK_ID, withMillis, Optional.empty()).playedAt())
                .isEqualTo(PLAYED_AT);
    }

    @Test
    void repeatPlaysOfOneTrackAreDifferentEvents() {
        // Real data: the same song scrobbled twice, two minutes apart.
        ListeningEvent first = new ListeningEvent(ID, TRACK_ID, PLAYED_AT, Optional.empty());
        ListeningEvent repeat =
                new ListeningEvent(
                        ListeningEventId.of(2),
                        TRACK_ID,
                        PLAYED_AT.plusSeconds(120),
                        Optional.empty());

        assertThat(first.trackId()).isEqualTo(repeat.trackId());
        assertThat(first.playedAt()).isNotEqualTo(repeat.playedAt());
    }

    @Test
    void rejectsNullId() {
        assertThatThrownBy(() -> new ListeningEvent(null, TRACK_ID, PLAYED_AT, Optional.empty()))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("listening event id");
    }

    @Test
    void rejectsNullTrackId() {
        assertThatThrownBy(() -> new ListeningEvent(ID, null, PLAYED_AT, Optional.empty()))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("track id");
    }

    @Test
    void rejectsNullPlayedAt() {
        assertThatThrownBy(() -> new ListeningEvent(ID, TRACK_ID, null, Optional.empty()))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("played at");
    }

    @Test
    void rejectsNullSource() {
        assertThatThrownBy(() -> new ListeningEvent(ID, TRACK_ID, PLAYED_AT, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("Optional.empty()");
    }
}
