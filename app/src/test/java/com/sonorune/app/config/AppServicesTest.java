package com.sonorune.app.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.core.domain.model.ArtworkImage;
import com.sonorune.core.domain.model.PlayReport;
import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.ports.RepositoryException;
import com.sonorune.infrastructure.artwork.cache.FileArtworkCache;
import com.sonorune.infrastructure.database.configuration.DatabaseStatus;
import com.sonorune.infrastructure.database.configuration.DatabaseStatus.State;
import com.sonorune.infrastructure.database.configuration.SqliteConnectionFactory;
import com.sonorune.infrastructure.database.repository.JdbcListeningEventRepository;
import com.sonorune.infrastructure.filesystem.AppDataPaths;
import com.sonorune.infrastructure.filesystem.BackgroundSettings;
import com.sonorune.infrastructure.filesystem.JsonLinesPendingPlayStore;
import com.sonorune.infrastructure.filesystem.SettingsStore;
import java.io.IOException;
import java.net.BindException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Integration test of the wiring: real settings file, real database, real receiver, all in a
 * temporary folder and on a free port, never the user's data or Sonorune's real port.
 */
class AppServicesTest {

    @TempDir Path tempDir;

    private AppDataPaths paths;
    private int freePort;

    @BeforeEach
    void setUp() throws IOException {
        // Linux rules with an absolute XDG_DATA_HOME put the data folder inside tempDir on any OS.
        paths = new AppDataPaths("Linux", Map.of("XDG_DATA_HOME", tempDir.toString()), tempDir);
        freePort = findFreePort();
        Path settings = paths.dataDirectory().resolve(SettingsStore.FILE_NAME);
        Files.createDirectories(settings.getParent());
        Files.writeString(settings, "webhook.port=" + freePort + "\n", StandardCharsets.UTF_8);
    }

    @Test
    void startsEverythingAndReturnsAWorkingWebhookUrl() throws Exception {
        try (AppServices services = new AppServices(paths)) {
            URI url = services.start();

            assertThat(url.toString())
                    .matches(
                            "http://127\\.0\\.0\\.1:"
                                    + freePort
                                    + "/webhook/webscrobbler/[0-9a-f]{32}");
            assertThat(paths.databaseFile()).exists();
            assertThat(post(url)).isEqualTo(200); // the receiver really answers
        }
    }

    @Test
    void aScrobbleSentToTheUrlIsSavedAndNowPlayingIsTracked() throws Exception {
        try (AppServices services = new AppServices(paths)) {
            URI url = services.start();

            assertThat(post(url, SCROBBLE)).isEqualTo(200);
            assertThat(post(url, NOW_PLAYING)).isEqualTo(200);

            List<RecentPlay> saved =
                    new JdbcListeningEventRepository(
                                    new SqliteConnectionFactory(paths.databaseFile()),
                                    Clock.systemUTC())
                            .findMostRecent(5);
            assertThat(saved).extracting(RecentPlay::trackTitle).containsExactly("Tempo");
            assertThat(services.playback().current().orElseThrow().song().trackTitle())
                    .isEqualTo("Juice");
        }
    }

    @Test
    void theUiUseCasesReadTheSavedPlaysAndThePlaybackState() throws Exception {
        try (AppServices services = new AppServices(paths)) {
            URI url = services.start();
            post(url, SCROBBLE);
            post(url, NOW_PLAYING);

            assertThat(services.recentPlays().execute())
                    .extracting(RecentPlay::trackTitle)
                    .containsExactly("Tempo");
            assertThat(services.nowPlaying().execute().orElseThrow().song().trackTitle())
                    .isEqualTo("Juice");
        }
    }

    @Test
    void tellsRegisteredListenersAboutEachNewPlay() throws Exception {
        try (AppServices services = new AppServices(paths)) {
            List<String> told = new CopyOnWriteArrayList<>();
            services.addPlayListener(play -> told.add(play.trackTitle()));
            URI url = services.start();

            post(url, SCROBBLE);
            post(url, SCROBBLE); // a duplicate delivery: saved once, told once

            assertThat(told).containsExactly("Tempo");
        }
    }

    @Test
    void refusesListenersAfterStart() throws Exception {
        try (AppServices services = new AppServices(paths)) {
            services.start();

            assertThatThrownBy(() -> services.addPlayListener(play -> {}))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void savesAndLoadsTheBackgroundSettingsNextToTheWebhookSettings() throws Exception {
        try (AppServices services = new AppServices(paths)) {
            URI url = services.start();
            assertThat(services.loadBackgroundSettings()).isEqualTo(BackgroundSettings.DEFAULTS);

            services.saveBackgroundSettings(BackgroundSettings.DEFAULTS.withRunInBackground(true));

            try (AppServices afterRestart = new AppServices(paths)) {
                assertThat(afterRestart.loadBackgroundSettings().runInBackground()).isTrue();
            }
            assertThat(post(url)).isEqualTo(200); // the webhook token was kept
        }
    }

    @Test
    void savesPlaysThatWereKeptWaitingDuringAnEarlierRun() throws Exception {
        PlayReport waiting =
                new PlayReport(
                        "Kept for later",
                        "Someone",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Instant.ofEpochSecond(1_796_317_758L),
                        Optional.empty());
        JsonLinesPendingPlayStore.inDataDirectoryOf(paths).add(waiting);

        try (AppServices services = new AppServices(paths)) {
            services.start();

            assertThat(services.recentPlays().execute())
                    .extracting(RecentPlay::trackTitle)
                    .containsExactly("Kept for later");
            assertThat(paths.pendingPlaysFile()).doesNotExist();
        }
    }

    @Test
    void keepsReceivingPlaysWhenTheHistoryIsDamaged() throws Exception {
        Files.writeString(paths.databaseFile(), "not a database", StandardCharsets.UTF_8);
        List<DatabaseStatus> told = new CopyOnWriteArrayList<>();

        try (AppServices services = new AppServices(paths)) {
            services.addDatabaseStatusListener(told::add);
            URI url = services.start(); // doesn't fail: the receiver runs

            assertThat(told).extracting(DatabaseStatus::state).containsExactly(State.DAMAGED);
            assertThat(post(url, SCROBBLE)).isEqualTo(200);
            assertThat(JsonLinesPendingPlayStore.inDataDirectoryOf(paths).findAll())
                    .extracting(PlayReport::trackTitle)
                    .containsExactly("Tempo");
            assertThatThrownBy(() -> services.recentPlays().execute())
                    .isInstanceOf(RepositoryException.class); // the history stays closed
            assertThat(Files.readString(paths.databaseFile())).isEqualTo("not a database");
        }
    }

    @Test
    void recoversOnceTheHistoryIsFixedAndSavesTheWaitingPlays() throws Exception {
        Files.writeString(paths.databaseFile(), "not a database", StandardCharsets.UTF_8);
        List<DatabaseStatus> told = new CopyOnWriteArrayList<>();

        try (AppServices services = new AppServices(paths)) {
            services.addDatabaseStatusListener(told::add);
            URI url = services.start();
            post(url, SCROBBLE);

            Files.delete(paths.databaseFile()); // the user moved the damaged file away
            services.retryNow(); // what the 5-minute schedule does

            assertThat(told)
                    .extracting(DatabaseStatus::state)
                    .containsExactly(State.DAMAGED, State.READY);
            assertThat(services.recentPlays().execute())
                    .extracting(RecentPlay::trackTitle)
                    .containsExactly("Tempo");
            assertThat(paths.pendingPlaysFile()).doesNotExist();
        }
    }

    @Test
    void explainsAHistoryProblemInPlainWords() {
        assertThat(AppServices.describeDatabaseProblem(DatabaseStatus.READY)).isEmpty();
        assertThat(AppServices.describeDatabaseProblem(new DatabaseStatus(State.DAMAGED, "x")))
                .get(org.assertj.core.api.InstanceOfAssertFactories.STRING)
                .contains("damaged")
                .contains("kept safe")
                .contains("backups");
        assertThat(AppServices.describeDatabaseProblem(new DatabaseStatus(State.UNAVAILABLE, "x")))
                .get(org.assertj.core.api.InstanceOfAssertFactories.STRING)
                .contains("kept safe")
                .contains("automatically");
    }

    @Test
    void aFailingDatabaseListenerDoesNotStopStartup() throws Exception {
        try (AppServices services = new AppServices(paths)) {
            services.addDatabaseStatusListener(
                    status -> {
                        throw new IllegalStateException("broken listener");
                    });

            URI url = services.start();

            assertThat(post(url, SCROBBLE)).isEqualTo(200);
        }
    }

    @Test
    void refusesDatabaseListenersAfterStart() throws Exception {
        try (AppServices services = new AppServices(paths)) {
            services.start();

            assertThatThrownBy(() -> services.addDatabaseStatusListener(status -> {}))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void closeStopsTheReceiver() throws Exception {
        URI url;
        try (AppServices services = new AppServices(paths)) {
            url = services.start();
        }

        assertThatThrownBy(() -> post(url)).isInstanceOf(IOException.class); // nothing listens
    }

    @Test
    void reportsAPortInUseAsABindException() throws Exception {
        try (ServerSocket occupied =
                        new ServerSocket(freePort, 0, java.net.InetAddress.getLoopbackAddress());
                AppServices services = new AppServices(paths)) {
            assertThat(occupied.isBound()).isTrue(); // another program holds the port
            assertThatThrownBy(services::start).isInstanceOf(BindException.class);
        }
    }

    @Test
    void closeIsSafeWhenStartNeverRan() {
        new AppServices(paths).close();
    }

    @Test
    void artworkUsesTheCacheFolderInTheDataDirectory() throws Exception {
        try (AppServices services = new AppServices(paths)) {
            // A cover placed in the cache folder by hand is found without any download.
            URI cover = URI.create("https://yt3.googleusercontent.com/test-cover");
            Path stored =
                    new FileArtworkCache(paths.artworkCacheDirectory())
                            .store(
                                    cover,
                                    ArtworkImage.fromBytes(
                                                    new byte[] {
                                                        (byte) 0xFF, (byte) 0xD8, (byte) 0xFF
                                                    })
                                            .orElseThrow());

            assertThat(services.artwork().cachedArtworkFor(cover)).contains(stored);
        }
    }

    @Test
    void explainsAPortInUseWithoutRevealingTheToken() {
        assertThat(AppServices.describeStartupFailure(new BindException("Address already in use")))
                .contains("another program")
                .contains("webhook.port");
        assertThat(AppServices.describeStartupFailure(new IllegalStateException("x")))
                .contains("Open log folder");
    }

    private static final String SCROBBLE =
            "{\"eventName\":\"scrobble\",\"time\":1796318304889,\"data\":{\"song\":{"
                    + "\"processed\":{\"track\":\"Tempo\",\"artist\":\"Lizzo\"},"
                    + "\"metadata\":{\"startTimestamp\":1796318100}}}}";
    private static final String NOW_PLAYING =
            "{\"eventName\":\"nowplaying\",\"time\":1796318400000,\"data\":{\"song\":{"
                    + "\"processed\":{\"track\":\"Juice\",\"artist\":\"Lizzo\"},"
                    + "\"metadata\":{\"startTimestamp\":1796318399}}}}";

    private static int post(URI url) throws IOException, InterruptedException {
        return post(url, "{\"eventName\":\"nowplaying\"}");
    }

    private static int post(URI url, String body) throws IOException, InterruptedException {
        HttpRequest request =
                HttpRequest.newBuilder(url)
                        .header("Origin", "chrome-extension://test")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
        return HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.discarding())
                .statusCode();
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
