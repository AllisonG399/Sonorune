package com.sonorune.core.application.service;

import com.sonorune.core.application.usecase.BuildMusicCard;
import com.sonorune.core.domain.model.CardDestination;
import com.sonorune.core.domain.model.CardSetup;
import com.sonorune.core.domain.model.CardStatus;
import com.sonorune.core.domain.model.CardStatus.State;
import com.sonorune.core.domain.model.CardToken;
import com.sonorune.core.domain.model.MusicCard;
import com.sonorune.core.ports.CardPublishException;
import com.sonorune.core.ports.CardPublisher;
import com.sonorune.core.ports.CardRenderer;
import com.sonorune.core.ports.CardTokenStore;
import com.sonorune.core.ports.CardTokenStoreException;
import com.sonorune.core.ports.RepositoryException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decides when the GitHub music card is published (ADR 0007), and publishes it.
 *
 * <p>{@link #tick()} is called about once a minute. It publishes when the card is turned on and set
 * up, when the card's content has changed since it was last published, and when at least {@value
 * #MIN_INTERVAL_MINUTES} minutes have passed since the last try (or longer, if GitHub asked to
 * wait). So the card follows the music (a new play, a song starting, pausing, or ending: an ended
 * song turns into "Last played" on its own) without ever pushing more than about six times an hour,
 * and never pushes an unchanged card.
 *
 * <p>Failures that may pass (offline, GitHub errors, rate limits, conflicts) are tried again at the
 * next allowed time. Failures only the user can fix (a rejected token, no access, a wrong name)
 * stop the tries until the setup or the token changes. Nothing here can affect recording plays:
 * every failure is caught and reported in the {@link CardStatus}.
 *
 * <p>Not thread-safe by itself: call it from one thread, as the app's card scheduler does.
 */
public final class CardPublishingService {

    /** The shortest time between two tries, as decided in ADR 0007. */
    public static final long MIN_INTERVAL_MINUTES = 10;

    private static final Logger LOG = LoggerFactory.getLogger(CardPublishingService.class);
    private static final Duration MIN_INTERVAL = Duration.ofMinutes(MIN_INTERVAL_MINUTES);

    private final BuildMusicCard buildCard;
    private final CardRenderer renderer;
    private final CardPublisher publisher;
    private final CardTokenStore tokens;
    private final Clock clock;
    private final List<Consumer<CardStatus>> listeners = new CopyOnWriteArrayList<>();

    private CardSetup setup = CardSetup.OFF;
    private CardStatus status = status(State.OFF, "");
    private MusicCard lastPublished; // null: nothing published with the current setup yet
    private Instant lastPublishedAt;
    private Instant nextAllowed = Instant.MIN; // the 10-minute interval, and GitHub's wish
    private Instant rateLimitedUntil = Instant.MIN; // GitHub's wish alone ("Publish now" obeys it)
    private boolean stopped; // a failure only the user can fix

    /**
     * Creates the service, turned off.
     *
     * @param buildCard decides what the card shows
     * @param renderer draws it
     * @param publisher puts it on GitHub
     * @param tokens where the token is kept
     * @param clock tells the time
     * @throws NullPointerException if an argument is null
     */
    public CardPublishingService(
            BuildMusicCard buildCard,
            CardRenderer renderer,
            CardPublisher publisher,
            CardTokenStore tokens,
            Clock clock) {
        this.buildCard = Objects.requireNonNull(buildCard, "card builder must not be null");
        this.renderer = Objects.requireNonNull(renderer, "renderer must not be null");
        this.publisher = Objects.requireNonNull(publisher, "publisher must not be null");
        this.tokens = Objects.requireNonNull(tokens, "token store must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Applies the user's settings. A changed destination publishes afresh; any change lifts a stop
     * caused by a failure only the user could fix.
     *
     * @param newSetup the settings
     * @throws NullPointerException if {@code newSetup} is null
     */
    public void configure(CardSetup newSetup) {
        Objects.requireNonNull(newSetup, "setup must not be null");
        if (!newSetup.destination().equals(setup.destination())) {
            lastPublished = null; // a new place: publish there too
        }
        setup = newSetup;
        stopped = false;
        refreshIdleStatus();
    }

    /** The token was saved or removed: lifts a stop caused by a rejected token. */
    public void tokenChanged() {
        stopped = false;
        refreshIdleStatus();
    }

    /** Publishes if the card changed and enough time has passed. Called about once a minute. */
    public void tick() {
        run(false);
    }

    /**
     * Publishes now, without waiting for the {@value #MIN_INTERVAL_MINUTES}-minute interval, for
     * the "Publish now" button. A rate limit set by GitHub is still respected.
     */
    public void publishNow() {
        stopped = false;
        run(true);
    }

    /**
     * Registers a listener for status changes, for the Settings section. Called on the scheduler's
     * thread.
     *
     * @param listener the listener
     */
    public void addStatusListener(Consumer<CardStatus> listener) {
        listeners.add(Objects.requireNonNull(listener, "listener must not be null"));
    }

    /** The current status. */
    public CardStatus status() {
        return status;
    }

    // --- the decision ---

    private void run(boolean now) {
        try {
            Optional<Ready> ready = checkReady();
            if (ready.isEmpty() || stopped) {
                return;
            }
            MusicCard card = buildCard.execute();
            if (card.equals(lastPublished) && !now) {
                return; // nothing new to show
            }
            Instant time = clock.instant();
            Instant earliest = now ? rateLimitedUntil : nextAllowed;
            if (time.isBefore(earliest)) {
                return; // too soon; the newest card goes out at the next allowed tick
            }
            publish(card, ready.get(), time);
        } catch (RepositoryException e) {
            LOG.warn("Couldn't read the history for the GitHub card; trying again later", e);
            retryLater(
                    "Couldn't read your listening history for the card; Sonorune tries again"
                            + " later.",
                    clock.instant().plus(MIN_INTERVAL));
        } catch (RuntimeException e) {
            // A last line of defence: the card must never break anything else.
            LOG.error("Publishing the GitHub card failed unexpectedly", e);
            retryLater(
                    "Something went wrong while publishing the card; Sonorune tries again later.",
                    clock.instant().plus(MIN_INTERVAL));
        }
    }

    private void publish(MusicCard card, Ready ready, Instant time) {
        String svg = renderer.render(card);
        nextAllowed = time.plus(MIN_INTERVAL); // every try counts against the limit
        try {
            publisher.publish(ready.destination(), svg, ready.token());
            lastPublished = card;
            lastPublishedAt = time;
            update(new CardStatus(State.PUBLISHED, "", Optional.of(time), Optional.empty()));
        } catch (CardPublishException e) {
            if (e.reason().isRetryable()) {
                if (e.reason() == CardPublishException.Reason.RATE_LIMITED) {
                    rateLimitedUntil = e.retryAfter().orElse(nextAllowed);
                }
                retryLater(e.getMessage(), e.retryAfter().orElse(nextAllowed));
            } else {
                stopped = true;
                update(
                        new CardStatus(
                                State.STOPPED, e.getMessage(), publishedAt(), Optional.empty()));
            }
        }
    }

    /** The destination and the token, or empty (with a status saying what's missing). */
    private Optional<Ready> checkReady() {
        if (!setup.enabled()) {
            update(status(State.OFF, ""));
            return Optional.empty();
        }
        if (setup.destination().isEmpty()) {
            update(status(State.NEEDS_SETUP, "Enter the repository to publish the card to."));
            return Optional.empty();
        }
        Optional<CardToken> token;
        try {
            token = tokens.load();
        } catch (CardTokenStoreException e) {
            update(status(State.NEEDS_SETUP, e.getMessage()));
            return Optional.empty();
        }
        if (token.isEmpty()) {
            update(status(State.NEEDS_SETUP, "Save a GitHub token to publish the card."));
            return Optional.empty();
        }
        return Optional.of(new Ready(setup.destination().get(), token.get()));
    }

    private void refreshIdleStatus() {
        if (checkReady().isPresent()) {
            update(
                    lastPublishedAt == null
                            ? status(State.WAITING, "The card is published with the next change.")
                            : new CardStatus(State.PUBLISHED, "", publishedAt(), Optional.empty()));
        }
    }

    private void retryLater(String message, Instant at) {
        nextAllowed = at.isAfter(nextAllowed) ? at : nextAllowed;
        update(new CardStatus(State.RETRYING, message, publishedAt(), Optional.of(nextAllowed)));
    }

    private Optional<Instant> publishedAt() {
        return Optional.ofNullable(lastPublishedAt);
    }

    private CardStatus status(State state, String message) {
        return new CardStatus(
                state, message, Optional.ofNullable(lastPublishedAt), Optional.empty());
    }

    private void update(CardStatus newStatus) {
        if (newStatus.equals(status)) {
            return;
        }
        status = newStatus;
        for (Consumer<CardStatus> listener : listeners) {
            try {
                listener.accept(newStatus);
            } catch (RuntimeException e) {
                LOG.error("A card status listener failed", e);
            }
        }
    }

    private record Ready(CardDestination destination, CardToken token) {}
}
