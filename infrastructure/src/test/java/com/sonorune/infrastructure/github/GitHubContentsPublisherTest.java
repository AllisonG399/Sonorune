package com.sonorune.infrastructure.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.sonorune.core.domain.model.CardDestination;
import com.sonorune.core.domain.model.CardToken;
import com.sonorune.core.ports.CardPublishException;
import com.sonorune.core.ports.CardPublishException.Reason;
import com.sonorune.core.ports.CardPublisher.Outcome;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Talks to a fake GitHub on this computer that behaves like the real contents API: it keeps files
 * with a version (sha) and refuses updates based on an outdated one. Never the real GitHub.
 */
class GitHubContentsPublisherTest {

    // Made up; not a real credential.
    private static final CardToken TOKEN =
            CardToken.of("github_pat_FAKE_token_for_tests_0123456789abcdefgh");
    private static final CardDestination DESTINATION =
            CardDestination.of("AllisonG399", "AllisonG399");
    private static final String FILE =
            "/repos/AllisonG399/AllisonG399/contents/assets/currently-listening.svg";
    private static final Instant NOW = Instant.parse("2026-12-04T15:00:00Z");
    private static final String SVG = "<svg>card</svg>";

    private final JsonMapper json = JsonMapper.builder().build();
    private final List<Recorded> requests = new CopyOnWriteArrayList<>();
    private final Map<String, StoredFile> files = new HashMap<>();
    private final Queue<Function<Recorded, Reply>> overrides = new ArrayDeque<>();
    private HttpServer server;
    private GitHubContentsPublisher publisher;

    @BeforeEach
    void startFakeGitHub() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::handle);
        server.start();
        HttpClient client =
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(2))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
        publisher =
                new GitHubContentsPublisher(
                        client,
                        URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                        Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void stopFakeGitHub() {
        server.stop(0);
    }

    // --- publishing ---

    @Test
    void createsTheFileWhenItDoesNotExistYet() {
        assertThat(publisher.publish(DESTINATION, SVG, TOKEN)).isEqualTo(Outcome.PUBLISHED);

        Recorded put = only("PUT");
        JsonNode body = json.readTree(put.body());
        assertThat(body.get("message").asString()).isEqualTo("🎵 Update currently listening");
        assertThat(body.get("branch").asString()).isEqualTo("main");
        assertThat(body.has("sha")).isFalse();
        assertThat(
                        new String(
                                Base64.getDecoder().decode(body.get("content").asString()),
                                StandardCharsets.UTF_8))
                .isEqualTo(SVG);
        assertThat(files.get(FILE).content()).isEqualTo(SVG);
    }

    @Test
    void updatesTheFileFromItsCurrentVersion() {
        files.put(FILE, new StoredFile("sha-1", "<svg>old card</svg>"));

        assertThat(publisher.publish(DESTINATION, SVG, TOKEN)).isEqualTo(Outcome.PUBLISHED);

        assertThat(json.readTree(only("PUT").body()).get("sha").asString()).isEqualTo("sha-1");
        assertThat(files.get(FILE).content()).isEqualTo(SVG);
    }

    @Test
    void skipsACardGitHubAlreadyHas() {
        files.put(FILE, new StoredFile("sha-1", SVG));

        assertThat(publisher.publish(DESTINATION, SVG, TOKEN)).isEqualTo(Outcome.UNCHANGED);

        assertThat(requests).extracting(Recorded::method).containsExactly("GET"); // no empty commit
    }

    @Test
    void readsTheFileFromTheChosenBranch() {
        CardDestination other =
                new CardDestination(
                        "AllisonG399", "AllisonG399", "my folder/card.svg", "feature/card");

        publisher.publish(other, SVG, TOKEN);

        Recorded get = requests.get(0);
        assertThat(get.path())
                .isEqualTo("/repos/AllisonG399/AllisonG399/contents/my%20folder/card.svg");
        assertThat(get.query()).isEqualTo("ref=feature%2Fcard");
        assertThat(json.readTree(only("PUT").body()).get("branch").asString())
                .isEqualTo("feature/card");
    }

    // --- the token stays secret ---

    @Test
    void sendsTheTokenOnlyInTheAuthorizationHeader() {
        publisher.publish(DESTINATION, SVG, TOKEN);

        for (Recorded request : requests) {
            assertThat(request.authorization()).isEqualTo("Bearer " + TOKEN.value());
            assertThat(request.path() + "?" + request.query()).doesNotContain(TOKEN.value());
            assertThat(request.body()).doesNotContain(TOKEN.value());
        }
    }

    @Test
    void identifiesItselfNeutrally() {
        publisher.publish(DESTINATION, SVG, TOKEN);

        Recorded get = requests.get(0);
        assertThat(get.headers().get("user-agent")).isEqualTo("Sonorune");
        assertThat(get.headers().get("accept")).isEqualTo("application/vnd.github+json");
        assertThat(get.headers().get("x-github-api-version")).isEqualTo("2022-11-28");
    }

    // --- failures, in plain words ---

    @Test
    void reportsARejectedToken() {
        overrides.add(request -> new Reply(401, "{\"message\":\"Bad credentials\"}", Map.of()));

        CardPublishException e = publishFails();

        assertThat(e.reason()).isEqualTo(Reason.BAD_TOKEN);
        assertThat(e.reason().isRetryable()).isFalse();
        assertThat(e.getMessage()).contains("rejected the token");
    }

    @Test
    void reportsATokenWithoutAccessToTheRepository() {
        overrides.add(
                request -> new Reply(403, "{\"message\":\"Resource not accessible\"}", Map.of()));

        CardPublishException e = publishFails();

        assertThat(e.reason()).isEqualTo(Reason.NO_ACCESS);
        assertThat(e.getMessage())
                .contains("AllisonG399/AllisonG399")
                .contains("Contents: read and write");
    }

    @Test
    void reportsAMissingRepositoryOrBranch() {
        overrides.add(request -> new Reply(404, "{}", Map.of())); // GET: no file yet
        overrides.add(request -> new Reply(404, "{\"message\":\"Not Found\"}", Map.of())); // PUT

        CardPublishException e = publishFails();

        assertThat(e.reason()).isEqualTo(Reason.NOT_FOUND);
        assertThat(e.getMessage()).contains("couldn't find");
    }

    @Test
    void waitsForTheRateLimitResetGitHubNames() {
        long reset = NOW.plusSeconds(600).getEpochSecond();
        overrides.add(
                request ->
                        new Reply(
                                403,
                                "{}",
                                Map.of(
                                        "x-ratelimit-remaining",
                                        "0",
                                        "x-ratelimit-reset",
                                        Long.toString(reset))));

        CardPublishException e = publishFails();

        assertThat(e.reason()).isEqualTo(Reason.RATE_LIMITED);
        assertThat(e.retryAfter()).contains(Instant.ofEpochSecond(reset));
    }

    @Test
    void waitsAsLongAsRetryAfterSays() {
        overrides.add(request -> new Reply(429, "{}", Map.of("retry-after", "60")));

        CardPublishException e = publishFails();

        assertThat(e.reason()).isEqualTo(Reason.RATE_LIMITED);
        assertThat(e.retryAfter()).contains(NOW.plusSeconds(60));
    }

    @Test
    void neverFollowsARedirectWithTheToken() {
        overrides.add(
                request ->
                        new Reply(301, "", Map.of("location", "https://elsewhere.example/steal")));

        CardPublishException e = publishFails();

        assertThat(e.reason()).isEqualTo(Reason.NOT_FOUND);
        assertThat(requests).hasSize(1);
    }

    @Test
    void reportsAGitHubServerErrorAsTemporary() {
        overrides.add(request -> new Reply(502, "Bad gateway", Map.of()));

        CardPublishException e = publishFails();

        assertThat(e.reason()).isEqualTo(Reason.UNAVAILABLE);
        assertThat(e.reason().isRetryable()).isTrue();
    }

    @Test
    void reportsAnUnreadableReplyAsTemporary() {
        overrides.add(request -> new Reply(200, "{not json", Map.of()));

        assertThat(publishFails().reason()).isEqualTo(Reason.UNAVAILABLE);
    }

    @Test
    void refusesToReplaceAFolder() {
        overrides.add(request -> new Reply(200, "[{\"type\":\"file\"}]", Map.of()));

        CardPublishException e = publishFails();

        assertThat(e.reason()).isEqualTo(Reason.NOT_FOUND);
        assertThat(e.getMessage()).contains("folder");
        assertThat(requests).extracting(Recorded::method).containsExactly("GET");
    }

    @Test
    void reportsAnUnreachableGitHubAsTemporary() {
        server.stop(0); // nothing listens any more

        assertThat(publishFails().reason()).isEqualTo(Reason.UNAVAILABLE);
    }

    @Test
    void triesOnceMoreWhenTheFileChangedMeanwhile() {
        files.put(FILE, new StoredFile("sha-1", "<svg>old</svg>"));
        overrides.add(this::behaveLikeGitHub); // GET as usual
        overrides.add(
                request -> {
                    files.put(FILE, new StoredFile("sha-2", "<svg>changed meanwhile</svg>"));
                    return new Reply(
                            409, "{\"message\":\"is at sha-2 but expected sha-1\"}", Map.of());
                });

        assertThat(publisher.publish(DESTINATION, SVG, TOKEN)).isEqualTo(Outcome.PUBLISHED);

        assertThat(requests)
                .extracting(Recorded::method)
                .containsExactly("GET", "PUT", "GET", "PUT");
        assertThat(files.get(FILE).content()).isEqualTo(SVG);
    }

    @Test
    void givesUpAfterASecondConflict() {
        for (int i = 0; i < 2; i++) {
            overrides.add(this::behaveLikeGitHub);
            overrides.add(request -> new Reply(422, "{}", Map.of()));
        }

        CardPublishException e = publishFails();

        assertThat(e.reason()).isEqualTo(Reason.CONFLICT);
        assertThat(e.reason().isRetryable()).isTrue();
    }

    @Test
    void neverPutsTheTokenInAnErrorMessage() {
        for (int status : new int[] {401, 403, 404, 429, 500}) {
            overrides.clear();
            overrides.add(
                    request ->
                            new Reply(status, "{\"message\":\"" + TOKEN.value() + "\"}", Map.of()));
            overrides.add(request -> new Reply(status, "{}", Map.of()));

            assertThat(publishFails().getMessage()).doesNotContain(TOKEN.value());
        }
    }

    @Test
    void createsAPublisherForGitHub() {
        assertThat(GitHubContentsPublisher.create()).isNotNull();
    }

    // --- the fake GitHub ---

    private CardPublishException publishFails() {
        try {
            publisher.publish(DESTINATION, SVG, TOKEN);
        } catch (CardPublishException e) {
            return e;
        }
        throw new AssertionError("expected publishing to fail");
    }

    private Recorded only(String method) {
        List<Recorded> matching = requests.stream().filter(r -> r.method().equals(method)).toList();
        assertThat(matching).hasSize(1);
        return matching.get(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            Map<String, String> headers = new HashMap<>();
            exchange.getRequestHeaders()
                    .forEach(
                            (name, values) ->
                                    headers.put(
                                            name.toLowerCase(java.util.Locale.ROOT),
                                            values.get(0)));
            Recorded request =
                    new Recorded(
                            exchange.getRequestMethod(),
                            exchange.getRequestURI().getRawPath(),
                            exchange.getRequestURI().getRawQuery(),
                            headers.get("authorization"),
                            new String(
                                    exchange.getRequestBody().readAllBytes(),
                                    StandardCharsets.UTF_8),
                            headers);
            requests.add(request);
            Function<Recorded, Reply> override = overrides.poll();
            Reply reply = override != null ? override.apply(request) : behaveLikeGitHub(request);
            reply.headers()
                    .forEach((name, value) -> exchange.getResponseHeaders().set(name, value));
            byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            }
        }
    }

    private Reply behaveLikeGitHub(Recorded request) {
        StoredFile current = files.get(request.path());
        if (request.method().equals("GET")) {
            if (current == null) {
                return new Reply(404, "{\"message\":\"Not Found\"}", Map.of());
            }
            String encoded =
                    Base64.getMimeEncoder()
                            .encodeToString(current.content().getBytes(StandardCharsets.UTF_8));
            return new Reply(
                    200,
                    json.writeValueAsString(
                            Map.of(
                                    "type",
                                    "file",
                                    "sha",
                                    current.sha(),
                                    "encoding",
                                    "base64",
                                    "content",
                                    encoded)),
                    Map.of());
        }
        JsonNode body = json.readTree(request.body());
        String expectedSha = body.has("sha") ? body.get("sha").asString() : null;
        String actualSha = current == null ? null : current.sha();
        if (!java.util.Objects.equals(expectedSha, actualSha)) {
            return new Reply(409, "{\"message\":\"sha mismatch\"}", Map.of());
        }
        String content =
                new String(
                        Base64.getDecoder().decode(body.get("content").asString()),
                        StandardCharsets.UTF_8);
        files.put(request.path(), new StoredFile("sha-" + (files.size() + 2), content));
        return new Reply(current == null ? 201 : 200, "{\"content\":{}}", Map.of());
    }

    private record Recorded(
            String method,
            String path,
            String query,
            String authorization,
            String body,
            Map<String, String> headers) {}

    private record Reply(int status, String body, Map<String, String> headers) {}

    private record StoredFile(String sha, String content) {}
}
