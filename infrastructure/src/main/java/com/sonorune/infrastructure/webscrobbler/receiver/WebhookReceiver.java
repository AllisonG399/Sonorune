package com.sonorune.infrastructure.webscrobbler.receiver;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The local HTTP server that receives Web Scrobbler webhooks (ADR 0005, ADR 0008).
 *
 * <p>It listens on {@code 127.0.0.1} only, so other computers can never reach it. Every request to
 * {@code /webhook/webscrobbler/<token>} is checked in this order, and the first failing check
 * decides the reply:
 *
 * <ol>
 *   <li>method isn't {@code POST}: <b>405</b>
 *   <li>token missing or wrong: <b>404</b>, as if the endpoint didn't exist
 *   <li>{@code Origin} present but not a browser extension (for example a web page): <b>403</b>
 *   <li>body larger than 64 KiB: <b>413</b>
 * </ol>
 *
 * <p>A request that passes is handed to the {@link WebhookSink}, whose {@link WebhookResult}
 * decides the reply. Requests that take more than {@value #TIMEOUT_SECONDS} seconds to arrive or to
 * be answered are dropped. The token is never logged: log messages never include the path.
 */
public final class WebhookReceiver implements AutoCloseable {

    /** The largest accepted body. Real payloads are 1.3–3.5 KB (ADR 0005). */
    public static final int MAX_BODY_BYTES = 64 * 1024;

    static final String PATH_PREFIX = "/webhook/webscrobbler/";
    static final int TIMEOUT_SECONDS = 10;

    private static final Logger LOG = LoggerFactory.getLogger(WebhookReceiver.class);
    static final int STOP_GRACE_SECONDS = 2;
    private static final int HANDLER_THREADS = 2;

    static {
        // The JDK HTTP server reads these once, when it is first used, so they are set here,
        // before any server is created. A value set on the command line is respected.
        setDefaultProperty("sun.net.httpserver.maxReqTime", Integer.toString(TIMEOUT_SECONDS));
        setDefaultProperty("sun.net.httpserver.maxRspTime", Integer.toString(TIMEOUT_SECONDS));
    }

    private final WebhookToken token;
    private final int requestedPort;
    private final WebhookSink sink;
    private final Object lock = new Object();
    private HttpServer server; // guarded by lock
    private ExecutorService executor; // guarded by lock

    /**
     * Creates a receiver. Nothing listens until {@link #start()}.
     *
     * @param settings the token and port to use
     * @param sink handles requests that pass the checks
     * @throws NullPointerException if any argument is null
     */
    public WebhookReceiver(WebhookSettings settings, WebhookSink sink) {
        this(
                Objects.requireNonNull(settings, "settings must not be null").token(),
                settings.port(),
                sink);
    }

    /** For tests: port 0 lets the operating system pick any free port. */
    WebhookReceiver(WebhookToken token, int port, WebhookSink sink) {
        this.token = Objects.requireNonNull(token, "token must not be null");
        this.requestedPort = port;
        this.sink = Objects.requireNonNull(sink, "sink must not be null");
    }

    /**
     * Starts listening on {@code 127.0.0.1}.
     *
     * @throws IOException if the port can't be used, for example because another program (or
     *     another copy of Sonorune) already uses it; this is a {@link java.net.BindException}
     * @throws IllegalStateException if the receiver is already running
     */
    public void start() throws IOException {
        synchronized (lock) {
            if (server != null) {
                throw new IllegalStateException("receiver is already running");
            }
            InetSocketAddress address =
                    new InetSocketAddress(InetAddress.getLoopbackAddress(), requestedPort);
            HttpServer created = HttpServer.create(address, 0);
            created.createContext(PATH_PREFIX, this::handle);
            executor = Executors.newFixedThreadPool(HANDLER_THREADS, new HandlerThreadFactory());
            created.setExecutor(executor);
            created.start();
            server = created;
            LOG.info("Web Scrobbler receiver listening on 127.0.0.1:{}", port());
        }
    }

    /**
     * Returns the port the receiver listens on, useful when it was started with port 0.
     *
     * @return the bound port
     * @throws IllegalStateException if the receiver isn't running
     */
    public int port() {
        return boundAddress().getPort();
    }

    /**
     * Returns the URL to paste into Web Scrobbler. It contains the secret token: show it to the
     * user, never log it.
     *
     * @return {@code http://127.0.0.1:<port>/webhook/webscrobbler/<token>}
     * @throws IllegalStateException if the receiver isn't running
     */
    public URI webhookUrl() {
        return URI.create("http://127.0.0.1:" + port() + PATH_PREFIX + token.value());
    }

    /**
     * Stops listening. New requests are refused at once; requests in progress get up to {@value
     * #STOP_GRACE_SECONDS} seconds to finish, so a scrobble arriving while Sonorune quits is still
     * saved and answered (M8). Does nothing if not running.
     */
    @Override
    public void close() {
        synchronized (lock) {
            if (server == null) {
                return;
            }
            server.stop(STOP_GRACE_SECONDS); // returns early once nothing is in progress
            executor.shutdown();
            try {
                if (!executor.awaitTermination(STOP_GRACE_SECONDS, TimeUnit.SECONDS)) {
                    LOG.warn("A webhook request didn't finish in time and was cut off");
                    executor.shutdownNow();
                }
            } catch (InterruptedException e) {
                executor.shutdownNow();
                Thread.currentThread().interrupt();
            }
            server = null;
            executor = null;
            LOG.info("Web Scrobbler receiver stopped");
        }
    }

    InetSocketAddress boundAddress() {
        synchronized (lock) {
            if (server == null) {
                throw new IllegalStateException("receiver is not running");
            }
            return server.getAddress();
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            exchange.sendResponseHeaders(statusFor(exchange), -1); // -1: no response body
        } catch (RuntimeException e) {
            // Never log the exchange or its URI: the path contains the token.
            LOG.error("Unexpected error while handling a webhook", e);
        }
    }

    private int statusFor(HttpExchange exchange) throws IOException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "POST");
            return 405;
        }
        if (!token.matches(tokenFromPath(exchange.getRequestURI().getRawPath()))) {
            LOG.warn("Rejected a webhook with a missing or wrong token");
            return 404;
        }
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && !isBrowserExtension(origin)) {
            LOG.warn("Rejected a webhook from a web page (Origin {})", origin);
            return 403;
        }
        byte[] body = readBody(exchange);
        if (body == null) {
            LOG.warn("Rejected a webhook larger than {} bytes", MAX_BODY_BYTES);
            return 413;
        }
        try {
            return sink.accept(body).statusCode();
        } catch (RuntimeException e) {
            LOG.error("Failed to handle a webhook", e);
            return WebhookResult.FAILED.statusCode();
        }
    }

    /** Returns the part after the prefix, or null if the path has extra segments or no token. */
    private static String tokenFromPath(String path) {
        if (path == null || !path.startsWith(PATH_PREFIX)) {
            return null;
        }
        String rest = path.substring(PATH_PREFIX.length());
        return rest.isEmpty() || rest.contains("/") ? null : rest;
    }

    private static boolean isBrowserExtension(String origin) {
        String lower = origin.toLowerCase(Locale.ROOT);
        return lower.startsWith("chrome-extension://") || lower.startsWith("moz-extension://");
    }

    /**
     * Reads at most {@link #MAX_BODY_BYTES}. Reads one byte more than allowed to detect an
     * oversized body even when the client sends no {@code Content-Length} (chunked) or a wrong one.
     *
     * @return the body, or null if it is too large
     */
    private static byte[] readBody(HttpExchange exchange) throws IOException {
        String declared = exchange.getRequestHeaders().getFirst("Content-Length");
        if (declared != null && isLargerThanLimit(declared)) {
            return null;
        }
        try (InputStream in = exchange.getRequestBody()) {
            byte[] body = in.readNBytes(MAX_BODY_BYTES + 1);
            return body.length > MAX_BODY_BYTES ? null : body;
        }
    }

    private static boolean isLargerThanLimit(String contentLength) {
        try {
            return Long.parseLong(contentLength.strip()) > MAX_BODY_BYTES;
        } catch (NumberFormatException e) {
            return false; // the read limit still applies
        }
    }

    private static void setDefaultProperty(String key, String value) {
        if (System.getProperty(key) == null) {
            System.setProperty(key, value);
        }
    }

    /** Names handler threads and marks them as daemons, so they never keep the app alive. */
    private static final class HandlerThreadFactory implements java.util.concurrent.ThreadFactory {
        private final AtomicInteger count = new AtomicInteger();

        @Override
        public Thread newThread(Runnable task) {
            Thread thread = new Thread(task, "webhook-receiver-" + count.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
