package com.sonorune.infrastructure.github;

import com.sonorune.core.domain.model.CardDestination;
import com.sonorune.core.domain.model.CardToken;
import com.sonorune.core.ports.CardPublishException;
import com.sonorune.core.ports.CardPublishException.Reason;
import com.sonorune.core.ports.CardPublisher;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes the music card through GitHub's REST API (ADR 0007): reads the file's current version,
 * skips the upload if GitHub already has exactly this card, and otherwise creates or updates it
 * with one commit.
 *
 * <p>Security: HTTPS to {@code api.github.com} only, with timeouts and a cap on what is read back;
 * redirects are not followed, so the token can never be sent to another host; the token travels
 * only in the {@code Authorization} header and never appears in a URL, a log, or an error.
 */
public final class GitHubContentsPublisher implements CardPublisher {

    /** The commit message, as with the original card. */
    static final String COMMIT_MESSAGE = "🎵 Update currently listening";

    private static final Logger LOG = LoggerFactory.getLogger(GitHubContentsPublisher.class);
    private static final URI GITHUB_API = URI.create("https://api.github.com");
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(ZoneId.systemDefault());

    private final HttpClient client;
    private final URI apiBase;
    private final Clock clock;
    private final JsonMapper json =
            JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    GitHubContentsPublisher(HttpClient client, URI apiBase, Clock clock) {
        this.client = Objects.requireNonNull(client, "client must not be null");
        this.apiBase = Objects.requireNonNull(apiBase, "api base must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * A publisher for github.com.
     *
     * @return the publisher
     */
    public static GitHubContentsPublisher create() {
        HttpClient client =
                HttpClient.newBuilder()
                        .connectTimeout(CONNECT_TIMEOUT)
                        .followRedirects(HttpClient.Redirect.NEVER) // the token stays with GitHub
                        .build();
        return new GitHubContentsPublisher(client, GITHUB_API, Clock.systemUTC());
    }

    @Override
    public Outcome publish(CardDestination destination, String svg, CardToken token) {
        Objects.requireNonNull(destination, "destination must not be null");
        Objects.requireNonNull(svg, "svg must not be null");
        Objects.requireNonNull(token, "token must not be null");
        byte[] content = svg.getBytes(StandardCharsets.UTF_8);
        try {
            return publishOnce(destination, content, token);
        } catch (Conflict first) {
            LOG.info("The card on GitHub changed meanwhile; trying once more");
            try {
                return publishOnce(destination, content, token);
            } catch (Conflict second) {
                throw failure(destination, Reason.CONFLICT, Optional.empty());
            }
        }
    }

    private Outcome publishOnce(CardDestination destination, byte[] content, CardToken token) {
        Optional<RemoteFile> current = readCurrent(destination, token);
        if (current.isPresent() && Arrays.equals(current.get().bytes(), content)) {
            LOG.info("The GitHub card is already up to date at {}", destination);
            return Outcome.UNCHANGED;
        }
        Map<String, String> body = new LinkedHashMap<>();
        body.put("message", COMMIT_MESSAGE);
        body.put("content", Base64.getEncoder().encodeToString(content));
        body.put("branch", destination.branch());
        current.ifPresent(file -> body.put("sha", file.sha()));
        HttpRequest put =
                request(contentsUri(destination, false), token)
                        .PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                        .header("Content-Type", "application/json")
                        .build();
        Response response = send(put, destination);
        if (response.status() == 200 || response.status() == 201) {
            LOG.info("Published the GitHub card to {}", destination);
            return Outcome.PUBLISHED;
        }
        if (response.status() == 409 || response.status() == 422) {
            throw new Conflict();
        }
        throw failure(destination, response);
    }

    /** The file's current version, or empty if it doesn't exist yet. */
    private Optional<RemoteFile> readCurrent(CardDestination destination, CardToken token) {
        HttpRequest get = request(contentsUri(destination, true), token).GET().build();
        Response response = send(get, destination);
        if (response.status() == 404) {
            return Optional.empty(); // a new file; if the repository is missing, the PUT says so
        }
        if (response.status() != 200) {
            throw failure(destination, response);
        }
        if (startsWith(response.body(), '[')) { // GitHub lists a folder's contents
            throw new CardPublishException(
                    Reason.NOT_FOUND,
                    "There is a folder at " + destination + ", not a file. Choose another path.",
                    Optional.empty());
        }
        ContentsFile file;
        try {
            file = json.readValue(response.body(), ContentsFile.class);
        } catch (JacksonException e) {
            LOG.warn("GitHub sent an unreadable reply for {}", destination);
            throw failure(destination, Reason.UNAVAILABLE, Optional.empty());
        }
        if (file.sha() == null || !"file".equals(file.type())) {
            throw new CardPublishException(
                    Reason.NOT_FOUND,
                    "There is something other than a file at "
                            + destination
                            + ". Choose another path.",
                    Optional.empty());
        }
        byte[] bytes = new byte[0];
        if (file.content() != null && "base64".equals(file.encoding())) {
            try {
                bytes = Base64.getMimeDecoder().decode(file.content());
            } catch (IllegalArgumentException e) {
                LOG.debug("Couldn't decode the card on GitHub; it will be replaced");
            }
        }
        return Optional.of(new RemoteFile(file.sha(), bytes));
    }

    private HttpRequest.Builder request(URI uri, CardToken token) {
        return HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + token.value())
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "Sonorune");
    }

    private URI contentsUri(CardDestination destination, boolean withRef) {
        String path =
                Arrays.stream(destination.path().split("/"))
                        .map(GitHubContentsPublisher::encode)
                        .collect(Collectors.joining("/"));
        String uri =
                apiBase
                        + "/repos/"
                        + encode(destination.owner())
                        + "/"
                        + encode(destination.repository())
                        + "/contents/"
                        + path;
        if (withRef) {
            uri += "?ref=" + encode(destination.branch());
        }
        return URI.create(uri);
    }

    private static String encode(String part) {
        return URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private Response send(HttpRequest request, CardDestination destination) {
        try {
            HttpResponse<InputStream> response =
                    client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (InputStream in = response.body()) {
                body = in.readNBytes(MAX_RESPONSE_BYTES);
            }
            return new Response(response.statusCode(), body, response.headers().map());
        } catch (IOException e) {
            LOG.warn(
                    "Couldn't reach GitHub to publish the card ({})", e.getClass().getSimpleName());
            throw failure(destination, Reason.UNAVAILABLE, Optional.empty());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failure(destination, Reason.UNAVAILABLE, Optional.empty());
        }
    }

    private CardPublishException failure(CardDestination destination, Response response) {
        int status = response.status();
        if (status == 401) {
            return failure(destination, Reason.BAD_TOKEN, Optional.empty());
        }
        if (status == 429 || (status == 403 && isRateLimited(response))) {
            return failure(destination, Reason.RATE_LIMITED, retryAfter(response));
        }
        if (status == 403) {
            return failure(destination, Reason.NO_ACCESS, Optional.empty());
        }
        if (status == 404 || (status >= 300 && status < 400)) {
            return failure(destination, Reason.NOT_FOUND, Optional.empty());
        }
        LOG.warn("GitHub answered {} while publishing the card", status);
        return failure(destination, Reason.UNAVAILABLE, Optional.empty());
    }

    private CardPublishException failure(
            CardDestination destination, Reason reason, Optional<Instant> retryAfter) {
        String message =
                switch (reason) {
                    case BAD_TOKEN ->
                            "GitHub rejected the token: it may be wrong, expired, or revoked."
                                    + " Create a new one and save it in Settings.";
                    case NO_ACCESS ->
                            "The token isn't allowed to change "
                                    + destination.owner()
                                    + "/"
                                    + destination.repository()
                                    + ". It needs access to that repository with \"Contents: read"
                                    + " and write\".";
                    case NOT_FOUND ->
                            "GitHub couldn't find "
                                    + destination.owner()
                                    + "/"
                                    + destination.repository()
                                    + " or its branch \""
                                    + destination.branch()
                                    + "\", or the token can't see it. Check the names in Settings.";
                    case RATE_LIMITED ->
                            "GitHub asked Sonorune to slow down; it tries again"
                                    + retryAfter
                                            .map(at -> " after " + TIME.format(at))
                                            .orElse(" later")
                                    + ".";
                    case CONFLICT ->
                            "The card changed on GitHub at the same moment; Sonorune tries again"
                                    + " later.";
                    case UNAVAILABLE ->
                            "Couldn't reach GitHub (offline, or GitHub had a problem); Sonorune"
                                    + " tries again later.";
                };
        LOG.warn("Publishing the GitHub card to {} failed: {}", destination, reason);
        return new CardPublishException(reason, message, retryAfter);
    }

    private static boolean startsWith(byte[] body, char first) {
        for (byte b : body) {
            if (!Character.isWhitespace(b)) {
                return b == first;
            }
        }
        return false;
    }

    private static boolean isRateLimited(Response response) {
        return "0".equals(response.header("x-ratelimit-remaining").orElse(null))
                || response.header("retry-after").isPresent();
    }

    private Optional<Instant> retryAfter(Response response) {
        Optional<Instant> fromRetryAfter =
                response.header("retry-after")
                        .flatMap(GitHubContentsPublisher::parseLong)
                        .map(seconds -> clock.instant().plusSeconds(seconds));
        if (fromRetryAfter.isPresent()) {
            return fromRetryAfter;
        }
        return response.header("x-ratelimit-reset")
                .flatMap(GitHubContentsPublisher::parseLong)
                .map(Instant::ofEpochSecond);
    }

    private static Optional<Long> parseLong(String value) {
        try {
            return Optional.of(Long.parseLong(value.strip()));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** The file's metadata from GitHub's contents API; unknown fields are ignored. */
    record ContentsFile(String type, String sha, String encoding, String content) {}

    private record RemoteFile(String sha, byte[] bytes) {}

    private record Response(int status, byte[] body, Map<String, List<String>> headers) {

        Optional<String> header(String name) {
            return headers.entrySet().stream()
                    .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                    .flatMap(entry -> entry.getValue().stream())
                    .findFirst();
        }
    }

    /** GitHub reported that the file changed between reading and writing it. */
    private static final class Conflict extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Conflict() {
            super(null, null, false, false); // control flow only: no stack trace
        }
    }
}
