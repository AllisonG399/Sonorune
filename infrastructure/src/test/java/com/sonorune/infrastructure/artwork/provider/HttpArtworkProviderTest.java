package com.sonorune.infrastructure.artwork.provider;

import static org.assertj.core.api.Assertions.assertThat;

import com.sonorune.core.domain.model.ArtworkImage;
import com.sonorune.core.domain.model.ImageFormat;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests every ADR 0010 rule against a local test server that misbehaves on purpose. Nothing here
 * touches the internet. The policy allows only this server's plain-HTTP address, which stands in
 * for "an allowlisted HTTPS host"; the real allowlist is tested in {@link ArtworkUrlPolicyTest}.
 */
class HttpArtworkProviderTest {

    private static final byte[] JPEG = jpeg(2_000);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0};
    private static final int LIMIT = 64 * 1024; // a small limit keeps the size tests fast

    private HttpServer server;
    private HttpArtworkProvider provider;
    private final AtomicInteger requests = new AtomicInteger();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::serve);
        server.start();
        String allowedPrefix = base() + "/";
        provider =
                new HttpArtworkProvider(
                        HttpClient.newBuilder()
                                .connectTimeout(Duration.ofSeconds(2))
                                .followRedirects(HttpClient.Redirect.NEVER)
                                .build(),
                        url -> url.toString().startsWith(allowedPrefix),
                        Duration.ofSeconds(1), // short, so the timeout tests are quick
                        LIMIT);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    // --- success ---

    @Test
    void downloadsAJpeg() {
        Optional<ArtworkImage> image = provider.download(url("/cover.jpg"));

        assertThat(image.map(ArtworkImage::format)).contains(ImageFormat.JPEG);
        assertThat(image.orElseThrow().bytes()).isEqualTo(JPEG);
    }

    @Test
    void downloadsAPng() {
        assertThat(provider.download(url("/cover.png")).map(ArtworkImage::format))
                .contains(ImageFormat.PNG);
    }

    @Test
    void followsARedirectToAnAllowedUrl() {
        assertThat(provider.download(url("/redirect-to-cover"))).isPresent();
    }

    // --- the URL policy ---

    @Test
    void neverContactsAUrlThePolicyRefuses() {
        assertThat(provider.download(URI.create("http://evil.example/cover.jpg"))).isEmpty();
        assertThat(requests).hasValue(0);
    }

    @Test
    void refusesARedirectToAUrlThePolicyRefuses() {
        // The first hop is allowed; the redirect target is not, so it is never requested.
        assertThat(provider.download(url("/redirect-to-evil"))).isEmpty();
        assertThat(requests).hasValue(1);
    }

    @Test
    void givesUpOnARedirectWithoutALocation() {
        assertThat(provider.download(url("/redirect-nowhere"))).isEmpty();
    }

    @Test
    void givesUpAfterTooManyRedirects() {
        assertThat(provider.download(url("/redirect-loop"))).isEmpty();
        assertThat(requests).hasValue(HttpArtworkProvider.MAX_REDIRECTS + 1);
    }

    // --- content ---

    @Test
    void rejectsAnHtmlPageServedAsAJpeg() {
        assertThat(provider.download(url("/html-claiming-jpeg"))).isEmpty();
    }

    @Test
    void rejectsAWebp() {
        assertThat(provider.download(url("/cover.webp"))).isEmpty();
    }

    @Test
    void rejectsErrorResponses() {
        assertThat(provider.download(url("/missing"))).isEmpty();
        assertThat(provider.download(url("/server-error"))).isEmpty();
    }

    // --- size ---

    @Test
    void acceptsAnImageExactlyAtTheLimit() {
        assertThat(provider.download(url("/at-limit"))).isPresent();
    }

    @Test
    void rejectsAnImageOverTheLimit() {
        assertThat(provider.download(url("/over-limit"))).isEmpty();
    }

    @Test
    void rejectsAnOversizedBodyWhoseContentLengthLies() {
        // The server announces a small size but sends far more: only the read limit catches it.
        assertThat(provider.download(url("/lying-length"))).isEmpty();
    }

    // --- timeouts ---

    @Test
    void givesUpOnAServerThatNeverAnswers() {
        long start = System.nanoTime();

        assertThat(provider.download(url("/never-answers"))).isEmpty();

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void givesUpOnABodyThatStallsHalfway() {
        long start = System.nanoTime();

        assertThat(provider.download(url("/stalls-midway"))).isEmpty();

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
    }

    // --- the test server ---

    private void serve(HttpExchange exchange) throws IOException {
        requests.incrementAndGet();
        try (exchange) {
            switch (exchange.getRequestURI().getPath()) {
                case "/cover.jpg", "/redirect-target" -> send(exchange, 200, "image/jpeg", JPEG);
                case "/cover.png" -> send(exchange, 200, "image/png", PNG);
                case "/cover.webp" ->
                        send(
                                exchange,
                                200,
                                "image/webp",
                                "RIFF0000WEBPVP8 ".getBytes(StandardCharsets.US_ASCII));
                case "/redirect-to-cover" -> redirect(exchange, "/redirect-target");
                case "/redirect-to-evil" -> redirect(exchange, "http://evil.example/cover.jpg");
                case "/redirect-loop" -> redirect(exchange, "/redirect-loop");
                case "/redirect-nowhere" -> exchange.sendResponseHeaders(302, -1); // no Location
                case "/html-claiming-jpeg" ->
                        send(
                                exchange,
                                200,
                                "image/jpeg",
                                "<!DOCTYPE html><h1>Not found</h1>"
                                        .getBytes(StandardCharsets.US_ASCII));
                case "/missing" -> send(exchange, 404, "text/plain", new byte[] {'x'});
                case "/server-error" -> send(exchange, 500, "text/plain", new byte[] {'x'});
                case "/at-limit" -> send(exchange, 200, "image/jpeg", jpeg(LIMIT));
                case "/over-limit" -> send(exchange, 200, "image/jpeg", jpeg(LIMIT + 1));
                case "/lying-length" -> {
                    exchange.getResponseHeaders().set("Content-Type", "image/jpeg");
                    exchange.sendResponseHeaders(200, 0); // 0 = chunked: no honest length
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(jpeg(LIMIT * 4));
                    }
                }
                case "/never-answers" -> sleep(5_000);
                case "/stalls-midway" -> {
                    exchange.sendResponseHeaders(200, JPEG.length);
                    OutputStream out = exchange.getResponseBody();
                    out.write(JPEG, 0, 100);
                    out.flush();
                    sleep(5_000); // the rest never comes in time
                }
                default -> send(exchange, 404, "text/plain", new byte[] {'x'});
            }
        } catch (IOException e) {
            // The client gave up first; expected in the timeout and size tests.
        }
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] body)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(302, -1);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** A byte array of {@code size} that starts like a JPEG. */
    private static byte[] jpeg(int size) {
        byte[] bytes = new byte[size];
        Arrays.fill(bytes, (byte) 0x42);
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        return bytes;
    }

    private String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private URI url(String path) {
        return URI.create(base() + path);
    }
}
