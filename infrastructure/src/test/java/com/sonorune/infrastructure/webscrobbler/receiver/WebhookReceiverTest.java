package com.sonorune.infrastructure.webscrobbler.receiver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.BindException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Integration test: a real receiver on a free port, called with a real HTTP client. Port 0 lets the
 * operating system choose, so tests never clash with each other or with a running Sonorune.
 */
class WebhookReceiverTest {

    private static final WebhookToken TOKEN = WebhookToken.of("9f2c6a1be0d34c5e8f7a6b5c4d3e2f1a");
    private static final String CHROME = "chrome-extension://hhinaapppaileiechjoiifaancjggfjm";
    private static final byte[] PAYLOAD =
            "{\"eventName\":\"scrobble\",\"data\":{}}".getBytes(StandardCharsets.UTF_8);

    private final HttpClient client =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final List<byte[]> received = new CopyOnWriteArrayList<>();

    private WebhookResult nextResult = WebhookResult.ACCEPTED;
    private WebhookReceiver receiver;

    @BeforeEach
    void startReceiver() throws IOException {
        receiver =
                new WebhookReceiver(
                        TOKEN,
                        0,
                        body -> {
                            received.add(body);
                            return nextResult;
                        });
        receiver.start();
    }

    @AfterEach
    void stopReceiver() {
        receiver.close();
    }

    // --- the happy path ---

    @Test
    void acceptsAValidWebhookAndPassesTheExactBodyToTheSink() throws Exception {
        HttpResponse<Void> response = post(receiver.webhookUrl(), PAYLOAD, CHROME);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(received).hasSize(1);
        assertThat(received.get(0)).isEqualTo(PAYLOAD);
    }

    @Test
    void acceptsAFirefoxExtensionAndRequestsWithoutAnOrigin() throws Exception {
        assertThat(post(receiver.webhookUrl(), PAYLOAD, "moz-extension://1234-abcd").statusCode())
                .isEqualTo(200);
        assertThat(post(receiver.webhookUrl(), PAYLOAD, null).statusCode()).isEqualTo(200);
    }

    @ParameterizedTest
    @EnumSource(WebhookResult.class)
    void repliesWithTheStatusTheSinkChose(WebhookResult result) throws Exception {
        nextResult = result;

        assertThat(post(receiver.webhookUrl(), PAYLOAD, CHROME).statusCode())
                .isEqualTo(result.statusCode());
    }

    @Test
    void repliesWith500IfTheSinkThrows() throws Exception {
        receiver.close();
        receiver =
                new WebhookReceiver(
                        TOKEN,
                        0,
                        body -> {
                            throw new IllegalStateException("boom");
                        });
        receiver.start();

        assertThat(post(receiver.webhookUrl(), PAYLOAD, CHROME).statusCode()).isEqualTo(500);
    }

    // --- 405: method ---

    @Test
    void rejectsMethodsOtherThanPost() throws Exception {
        HttpResponse<Void> response =
                client.send(
                        HttpRequest.newBuilder(receiver.webhookUrl()).GET().build(),
                        BodyHandlers.discarding());

        assertThat(response.statusCode()).isEqualTo(405);
        assertThat(response.headers().firstValue("Allow")).contains("POST");
        assertThat(received).isEmpty();
    }

    // --- 404: token ---

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/webhook/webscrobbler/0f2c6a1be0d34c5e8f7a6b5c4d3e2f1a", // wrong token
                "/webhook/webscrobbler/9F2C6A1BE0D34C5E8F7A6B5C4D3E2F1A", // wrong case
                "/webhook/webscrobbler/", // no token
                "/webhook/webscrobbler/9f2c6a1be0d34c5e8f7a6b5c4d3e2f1a/extra", // extra segment
                "/webhook/other", // another path
                "/"
            })
    void hidesTheEndpointWithoutTheRightToken(String path) throws Exception {
        HttpResponse<Void> response = post(urlWithPath(path), PAYLOAD, CHROME);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(received).isEmpty();
    }

    // --- 403: Origin ---

    @ParameterizedTest
    @ValueSource(strings = {"https://evil.example", "http://localhost:8080", "null"})
    void rejectsRequestsFromWebPages(String origin) throws Exception {
        HttpResponse<Void> response = post(receiver.webhookUrl(), PAYLOAD, origin);

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(received).isEmpty();
    }

    // --- 413: size ---

    @Test
    void acceptsABodyOfExactlyTheLimit() throws Exception {
        assertThat(
                        post(receiver.webhookUrl(), bytes(WebhookReceiver.MAX_BODY_BYTES), CHROME)
                                .statusCode())
                .isEqualTo(200);
    }

    @Test
    void rejectsABodyOverTheLimit() throws Exception {
        HttpResponse<Void> response =
                post(receiver.webhookUrl(), bytes(WebhookReceiver.MAX_BODY_BYTES + 1), CHROME);

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(received).isEmpty();
    }

    @Test
    void rejectsAnOversizedBodySentWithoutAContentLength() throws Exception {
        // ofInputStream sends the body in chunks, with no Content-Length header, so only the
        // read limit can catch it.
        byte[] tooLarge = bytes(WebhookReceiver.MAX_BODY_BYTES + 1024);
        BodyPublisher chunked =
                BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(tooLarge));

        HttpResponse<Void> response =
                client.send(
                        HttpRequest.newBuilder(receiver.webhookUrl())
                                .header("Origin", CHROME)
                                .POST(chunked)
                                .build(),
                        BodyHandlers.discarding());

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(received).isEmpty();
    }

    // --- the checks run in the documented order ---

    @Test
    void checksTheMethodBeforeTheToken() throws Exception {
        HttpResponse<Void> response =
                client.send(
                        HttpRequest.newBuilder(urlWithPath("/webhook/webscrobbler/wrong"))
                                .GET()
                                .build(),
                        BodyHandlers.discarding());

        assertThat(response.statusCode()).isEqualTo(405);
    }

    @Test
    void checksTheTokenBeforeTheOrigin() throws Exception {
        HttpResponse<Void> response =
                post(urlWithPath("/webhook/webscrobbler/wrong"), PAYLOAD, "https://evil.example");

        assertThat(response.statusCode()).isEqualTo(404);
    }

    // --- lifecycle and binding ---

    @Test
    void listensOnTheLoopbackAddressOnly() {
        assertThat(receiver.boundAddress().getAddress().isLoopbackAddress()).isTrue();
    }

    @Test
    void buildsTheUrlToPasteIntoWebScrobbler() {
        assertThat(receiver.webhookUrl())
                .hasToString(
                        "http://127.0.0.1:"
                                + receiver.port()
                                + "/webhook/webscrobbler/"
                                + TOKEN.value());
    }

    @Test
    void failsToStartWhenThePortIsAlreadyInUse() {
        try (WebhookReceiver second =
                new WebhookReceiver(TOKEN, receiver.port(), body -> nextResult)) {
            assertThatThrownBy(second::start).isInstanceOf(BindException.class);
        }
    }

    @Test
    void cannotBeStartedTwice() {
        assertThatThrownBy(receiver::start).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void letsARequestInProgressFinishWhenClosing() throws Exception {
        CountDownLatch inSink = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        receiver.close();
        receiver =
                new WebhookReceiver(
                        TOKEN,
                        0,
                        body -> {
                            inSink.countDown();
                            try {
                                release.await(5, TimeUnit.SECONDS); // a slow save
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                            }
                            return WebhookResult.ACCEPTED;
                        });
        receiver.start();
        URI url = receiver.webhookUrl();
        CompletableFuture<Integer> status =
                CompletableFuture.supplyAsync(
                        () -> {
                            try {
                                return post(url, PAYLOAD, CHROME).statusCode();
                            } catch (Exception e) {
                                throw new IllegalStateException(e);
                            }
                        });
        assertThat(inSink.await(5, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Void> closing = CompletableFuture.runAsync(receiver::close);
        Thread.sleep(300); // Sonorune is quitting while the save is still running
        release.countDown();

        assertThat(status.get(5, TimeUnit.SECONDS)).isEqualTo(200);
        closing.get(5, TimeUnit.SECONDS);
    }

    @Test
    void closingAnIdleReceiverIsQuick() {
        long start = System.nanoTime();

        receiver.close();

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1500));
    }

    @Test
    void closingTwiceIsHarmless() {
        receiver.close();
        receiver.close();

        assertThatThrownBy(receiver::port).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void acceptsWebhookSettings() throws IOException {
        // The public constructor; port 0 isn't a valid setting, so start on a real free port.
        int freePort = receiver.port();
        receiver.close();

        try (WebhookReceiver fromSettings =
                new WebhookReceiver(new WebhookSettings(TOKEN, freePort), body -> nextResult)) {
            fromSettings.start();
            assertThat(fromSettings.port()).isEqualTo(freePort);
        }
    }

    // --- helpers ---

    private HttpResponse<Void> post(URI url, byte[] body, String origin)
            throws IOException, InterruptedException {
        HttpRequest.Builder request =
                HttpRequest.newBuilder(url)
                        .header("Content-Type", "application/json")
                        .POST(BodyPublishers.ofByteArray(body));
        if (origin != null) {
            request.header("Origin", origin);
        }
        return client.send(request.build(), BodyHandlers.discarding());
    }

    private URI urlWithPath(String path) {
        return URI.create("http://127.0.0.1:" + receiver.port() + path);
    }

    private static byte[] bytes(int size) {
        byte[] body = new byte[size];
        java.util.Arrays.fill(body, (byte) 'x');
        return body;
    }
}
