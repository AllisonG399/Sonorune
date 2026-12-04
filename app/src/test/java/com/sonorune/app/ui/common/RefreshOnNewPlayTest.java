package com.sonorune.app.ui.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.PlayReport;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RefreshOnNewPlayTest {

    private final QueuedExecutor uiThread = new QueuedExecutor();
    private int refreshes;
    private final RefreshOnNewPlay listener = new RefreshOnNewPlay(uiThread, () -> refreshes++);

    @Test
    void refreshesOnTheUiThreadNotTheWebhookThread() {
        listener.playSaved(play("Hero"));

        assertThat(refreshes).isZero(); // the webhook thread only hands it over

        uiThread.runAll();
        assertThat(refreshes).isEqualTo(1);
    }

    @Test
    void playsThatArriveTogetherShareOneRefresh() {
        listener.playSaved(play("Hero"));
        listener.playSaved(play("Chokehold"));
        listener.playSaved(play("Run Away to Mars"));

        uiThread.runAll();

        assertThat(refreshes).isEqualTo(1);
    }

    @Test
    void aPlayAfterTheRefreshGetsItsOwnRefresh() {
        listener.playSaved(play("Hero"));
        uiThread.runAll();

        listener.playSaved(play("Chokehold"));
        uiThread.runAll();

        assertThat(refreshes).isEqualTo(2);
    }

    @Test
    void aPlaySavedDuringTheRefreshGetsAnotherRefresh() {
        RefreshOnNewPlay[] self = new RefreshOnNewPlay[1];
        int[] count = new int[1];
        self[0] =
                new RefreshOnNewPlay(
                        uiThread,
                        () -> {
                            count[0]++;
                            if (count[0] == 1) {
                                self[0].playSaved(play("Chokehold")); // arrives mid-refresh
                            }
                        });

        self[0].playSaved(play("Hero"));
        uiThread.runAll();

        assertThat(count[0]).isEqualTo(2);
    }

    @Test
    void rejectsMissingArguments() {
        assertThatThrownBy(() -> new RefreshOnNewPlay(null, () -> {}))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new RefreshOnNewPlay(uiThread, null))
                .isInstanceOf(NullPointerException.class);
    }

    private static PlayReport play(String title) {
        return new PlayReport(
                title,
                "Someone",
                Optional.empty(),
                Optional.empty(),
                Optional.of(Duration.ofSeconds(200)),
                Optional.empty(),
                Instant.parse("2026-12-04T12:00:00Z"),
                Optional.of("youtube-music"));
    }
}
