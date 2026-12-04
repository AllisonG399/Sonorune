package com.sonorune.infrastructure.artwork.provider;

import com.sonorune.core.domain.model.ArtworkImage;
import com.sonorune.core.ports.ArtworkProvider;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Downloads album artwork over HTTP(S) with {@link HttpClient}, following ADR 0010:
 *
 * <ul>
 *   <li>Only URLs the {@link ArtworkUrlPolicy} allows are requested: HTTPS to allowlisted hosts in
 *       production.
 *   <li>Redirects are followed by this class, not the client, so the policy is checked again for
 *       every hop. At most {@value #MAX_REDIRECTS} redirects are followed.
 *   <li>5 seconds to connect, 10 seconds for the whole download, redirects included.
 *   <li>At most 5 MiB, enforced while reading ({@link LimitedBodySubscriber}).
 *   <li>The body must be a JPEG or PNG by its magic bytes ({@link ArtworkImage#fromBytes}).
 * </ul>
 *
 * <p>Every failure gives an empty result and a warning in the log, never an exception. Blocks for
 * up to the total timeout: call it from a background thread.
 */
public final class HttpArtworkProvider implements ArtworkProvider {

    /** The largest accepted image: 5 MiB. */
    public static final int MAX_BYTES = 5 * 1024 * 1024;

    static final int MAX_REDIRECTS = 3;

    private static final Logger LOG = LoggerFactory.getLogger(HttpArtworkProvider.class);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration TOTAL_TIMEOUT = Duration.ofSeconds(10);
    private static final Set<Integer> REDIRECT_STATUSES = Set.of(301, 302, 303, 307, 308);

    private final HttpClient client;
    private final ArtworkUrlPolicy policy;
    private final Duration totalTimeout;
    private final int maxBytes;

    /** For tests: a client, policy, timeout, and size limit of their own. */
    HttpArtworkProvider(
            HttpClient client, ArtworkUrlPolicy policy, Duration totalTimeout, int maxBytes) {
        this.client = Objects.requireNonNull(client, "client must not be null");
        this.policy = Objects.requireNonNull(policy, "policy must not be null");
        this.totalTimeout = Objects.requireNonNull(totalTimeout, "timeout must not be null");
        this.maxBytes = maxBytes;
    }

    /**
     * Creates the production provider with the ADR 0010 policy, timeouts, and size limit.
     *
     * @return the provider
     */
    public static HttpArtworkProvider create() {
        HttpClient client =
                HttpClient.newBuilder()
                        .connectTimeout(CONNECT_TIMEOUT)
                        .followRedirects(HttpClient.Redirect.NEVER) // we check each hop ourselves
                        .build();
        return new HttpArtworkProvider(
                client, ArtworkUrlPolicy.adr0010(), TOTAL_TIMEOUT, MAX_BYTES);
    }

    @Override
    public Optional<ArtworkImage> download(URI url) {
        Objects.requireNonNull(url, "url must not be null");
        Instant deadline = Instant.now().plus(totalTimeout);
        URI current = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (!policy.allows(current)) {
                LOG.warn("Skipped artwork from a URL that isn't allowed (ADR 0010): {}", current);
                return Optional.empty();
            }
            HttpResponse<byte[]> response = fetch(current, deadline).orElse(null);
            if (response == null) {
                return Optional.empty();
            }
            int status = response.statusCode();
            if (REDIRECT_STATUSES.contains(status)) {
                Optional<String> location = response.headers().firstValue("Location");
                if (location.isEmpty()) {
                    LOG.warn("Artwork redirect without a Location header: {}", current);
                    return Optional.empty();
                }
                current = current.resolve(location.get());
                continue;
            }
            if (status != 200) {
                LOG.warn("Artwork download failed with HTTP {}: {}", status, current);
                return Optional.empty();
            }
            Optional<ArtworkImage> image = ArtworkImage.fromBytes(response.body());
            if (image.isEmpty()) {
                LOG.warn("Artwork at {} is not a JPEG or PNG; ignored", current);
            }
            return image;
        }
        LOG.warn("Artwork at {} redirected more than {} times; ignored", url, MAX_REDIRECTS);
        return Optional.empty();
    }

    private Optional<HttpResponse<byte[]>> fetch(URI url, Instant deadline) {
        long remainingMillis = Duration.between(Instant.now(), deadline).toMillis();
        if (remainingMillis <= 0) {
            LOG.warn("Artwork download timed out: {}", url);
            return Optional.empty();
        }
        HttpRequest request =
                HttpRequest.newBuilder(url)
                        .timeout(Duration.ofMillis(remainingMillis))
                        .header("Accept", "image/jpeg, image/png")
                        .GET()
                        .build();
        CompletableFuture<HttpResponse<byte[]>> pending =
                client.sendAsync(request, info -> new LimitedBodySubscriber(maxBytes));
        try {
            // The request timeout covers waiting for headers; this also bounds reading the body.
            return Optional.of(pending.get(remainingMillis, TimeUnit.MILLISECONDS));
        } catch (TimeoutException e) {
            pending.cancel(true);
            LOG.warn("Artwork download timed out: {}", url);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof LimitedBodySubscriber.TooLargeException) {
                LOG.warn("Artwork at {} is larger than {} bytes; ignored", url, maxBytes);
            } else {
                LOG.warn("Artwork download failed: {} ({})", url, e.getCause().toString());
            }
        } catch (InterruptedException e) {
            pending.cancel(true);
            Thread.currentThread().interrupt(); // keep the interrupt for whoever stops the thread
        }
        return Optional.empty();
    }
}
