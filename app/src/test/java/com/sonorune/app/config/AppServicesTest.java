package com.sonorune.app.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sonorune.infrastructure.filesystem.AppDataPaths;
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
import java.util.Map;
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
    void explainsAPortInUseWithoutRevealingTheToken() {
        assertThat(AppServices.describeStartupFailure(new BindException("Address already in use")))
                .contains("already in use")
                .contains("webhook.port");
        assertThat(AppServices.describeStartupFailure(new IllegalStateException("x")))
                .contains("see the log");
    }

    private static int post(URI url) throws IOException, InterruptedException {
        HttpRequest request =
                HttpRequest.newBuilder(url)
                        .header("Origin", "chrome-extension://test")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"eventName\":\"nowplaying\"}"))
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
