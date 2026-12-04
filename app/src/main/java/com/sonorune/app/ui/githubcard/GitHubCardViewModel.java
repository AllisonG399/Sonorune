package com.sonorune.app.ui.githubcard;

import com.sonorune.app.ui.common.BackgroundRunner;
import com.sonorune.core.domain.model.CardDestination;
import com.sonorune.core.domain.model.CardSetup;
import com.sonorune.core.domain.model.CardStatus;
import com.sonorune.core.domain.model.CardToken;
import com.sonorune.core.ports.CardTokenStoreException;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

/**
 * The state of the "GitHub card" settings (ADR 0007): whether the card is published, where, the
 * token (only ever as "saved" or "not saved"), and the card's status in plain words.
 *
 * <p>Everything that touches files, the system's secure storage, or the network runs on a
 * background thread. Methods and property changes happen on the JavaFX Application Thread.
 */
public final class GitHubCardViewModel {

    /** GitHub's page for creating a fine-grained personal access token. */
    static final URI TOKEN_HELP =
            URI.create("https://github.com/settings/personal-access-tokens/new");

    static final String NO_TOKEN = "No token saved yet.";
    static final String TOKEN_SAVED = "Token saved in the system's secure storage.";

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    private final GitHubCardActions actions;
    private final BackgroundRunner background;
    private final Clock clock;

    private CardSetup setup = CardSetup.OFF;
    private boolean loading;

    private final ReadOnlyBooleanWrapper enabled = new ReadOnlyBooleanWrapper(false);
    private final ReadOnlyStringWrapper owner = new ReadOnlyStringWrapper("");
    private final ReadOnlyStringWrapper repository = new ReadOnlyStringWrapper("");
    private final ReadOnlyStringWrapper path =
            new ReadOnlyStringWrapper(CardDestination.DEFAULT_PATH);
    private final ReadOnlyStringWrapper branch =
            new ReadOnlyStringWrapper(CardDestination.DEFAULT_BRANCH);
    private final ReadOnlyStringWrapper repositoryMessage = new ReadOnlyStringWrapper("");
    private final ReadOnlyBooleanWrapper tokenSaved = new ReadOnlyBooleanWrapper(false);
    private final ReadOnlyStringWrapper tokenMessage = new ReadOnlyStringWrapper(NO_TOKEN);
    private final ReadOnlyStringWrapper status =
            new ReadOnlyStringWrapper("Off. Your card isn't published.");
    private final ReadOnlyBooleanWrapper problem = new ReadOnlyBooleanWrapper(false);

    /**
     * Creates the view model, off, until {@link #loaded} reports the saved settings.
     *
     * @param actions what the settings can do
     * @param background runs the blocking actions off the JavaFX thread
     * @param clock tells the time, for "Published at 15:20"
     * @throws NullPointerException if an argument is null
     */
    public GitHubCardViewModel(
            GitHubCardActions actions, BackgroundRunner background, Clock clock) {
        this.actions = Objects.requireNonNull(actions, "actions must not be null");
        this.background = Objects.requireNonNull(background, "background must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Shows the saved settings.
     *
     * @param saved the card's settings
     * @param hasToken whether a token is saved
     */
    public void loaded(CardSetup saved, boolean hasToken) {
        setup = Objects.requireNonNull(saved, "setup must not be null");
        loading = true;
        try {
            enabled.set(saved.enabled());
        } finally {
            loading = false;
        }
        saved.destination()
                .ifPresent(
                        destination -> {
                            owner.set(destination.owner());
                            repository.set(destination.repository());
                            path.set(destination.path());
                            branch.set(destination.branch());
                        });
        tokenSaved.set(hasToken);
        tokenMessage.set(hasToken ? TOKEN_SAVED : NO_TOKEN);
    }

    /** The token store couldn't be read at startup; says so instead of "no token". */
    public void tokenUnreadable(String message) {
        tokenSaved.set(false);
        tokenMessage.set(Objects.requireNonNull(message, "message must not be null"));
    }

    /**
     * The user turned the card on or off.
     *
     * @param on whether to publish the card
     */
    public void setEnabled(boolean on) {
        if (loading || on == setup.enabled()) {
            return;
        }
        enabled.set(on);
        apply(new CardSetup(on, setup.destination()));
    }

    /**
     * The user saved the repository. Empty path and branch mean the defaults.
     *
     * @return true if the input was valid and is being saved
     */
    public boolean saveRepository(
            String newOwner, String newRepository, String newPath, String newBranch) {
        CardDestination destination;
        try {
            destination =
                    new CardDestination(
                            orEmpty(newOwner),
                            orEmpty(newRepository),
                            orDefault(newPath, CardDestination.DEFAULT_PATH),
                            orDefault(newBranch, CardDestination.DEFAULT_BRANCH));
        } catch (IllegalArgumentException e) {
            repositoryMessage.set(capitalise(e.getMessage()) + ".");
            return false;
        }
        owner.set(destination.owner());
        repository.set(destination.repository());
        path.set(destination.path());
        branch.set(destination.branch());
        repositoryMessage.set("Saved.");
        apply(new CardSetup(setup.enabled(), Optional.of(destination)));
        return true;
    }

    /**
     * The user pasted a token and clicked "Save token". The text never appears anywhere else.
     *
     * @param text the pasted token
     * @return true if it looked like a token and is being saved
     */
    public boolean saveToken(String text) {
        CardToken token;
        try {
            token = CardToken.of(orEmpty(text));
        } catch (IllegalArgumentException e) {
            tokenMessage.set(capitalise(e.getMessage()) + ".");
            return false;
        }
        tokenMessage.set("Saving…");
        background.run(
                "Saving the GitHub token",
                () -> {
                    actions.saveToken(token);
                    return true;
                },
                saved -> {
                    tokenSaved.set(true);
                    tokenMessage.set(TOKEN_SAVED);
                },
                this::tokenFailure);
        return true;
    }

    /** The user clicked "Remove token". */
    public void removeToken() {
        background.run(
                "Removing the GitHub token",
                () -> {
                    actions.removeToken();
                    return true;
                },
                removed -> {
                    tokenSaved.set(false);
                    tokenMessage.set(NO_TOKEN);
                },
                this::tokenFailure);
    }

    /** The user clicked "Publish now". */
    public void publishNow() {
        status.set("Publishing…");
        problem.set(false);
        actions.publishNow();
    }

    /** The user clicked "Open preview": draws the card and opens it, without publishing. */
    public void openPreview() {
        background.run(
                "Drawing the card preview",
                actions::renderPreview,
                file -> actions.open(file.toUri()),
                failure -> {
                    status.set(
                            "Couldn't draw the preview. Settings → Open log folder has the"
                                    + " details.");
                    problem.set(true);
                });
    }

    /** The user clicked "How to create a token". */
    public void openTokenHelp() {
        actions.open(TOKEN_HELP);
    }

    /**
     * The card's status changed.
     *
     * @param card the new status
     */
    public void statusChanged(CardStatus card) {
        Objects.requireNonNull(card, "status must not be null");
        problem.set(
                card.state() == CardStatus.State.RETRYING
                        || card.state() == CardStatus.State.STOPPED);
        status.set(
                switch (card.state()) {
                    case OFF -> "Off. Your card isn't published.";
                    case NEEDS_SETUP -> card.message();
                    case WAITING -> "Ready. The card is published with the next change.";
                    case PUBLISHED ->
                            card.publishedAt()
                                    .map(at -> "Published " + when(at) + ".")
                                    .orElse("Published.");
                    case RETRYING ->
                            card.message()
                                    + card.nextAttempt()
                                            .map(at -> " Next try " + when(at) + ".")
                                            .orElse("");
                    case STOPPED -> "Stopped: " + card.message();
                });
    }

    // --- properties for the view ---

    /** Whether the card is published. */
    public ReadOnlyBooleanProperty enabledProperty() {
        return enabled.getReadOnlyProperty();
    }

    /** The saved owner, to fill the field. */
    public ReadOnlyStringProperty ownerProperty() {
        return owner.getReadOnlyProperty();
    }

    /** The saved repository, to fill the field. */
    public ReadOnlyStringProperty repositoryProperty() {
        return repository.getReadOnlyProperty();
    }

    /** The saved path, to fill the field. */
    public ReadOnlyStringProperty pathProperty() {
        return path.getReadOnlyProperty();
    }

    /** The saved branch, to fill the field. */
    public ReadOnlyStringProperty branchProperty() {
        return branch.getReadOnlyProperty();
    }

    /** "Saved." or what is wrong with the repository input. */
    public ReadOnlyStringProperty repositoryMessageProperty() {
        return repositoryMessage.getReadOnlyProperty();
    }

    /** Whether a token is saved. */
    public ReadOnlyBooleanProperty tokenSavedProperty() {
        return tokenSaved.getReadOnlyProperty();
    }

    /** About the token: saved, not saved, or what went wrong. Never the token itself. */
    public ReadOnlyStringProperty tokenMessageProperty() {
        return tokenMessage.getReadOnlyProperty();
    }

    /** The card's status in plain words. */
    public ReadOnlyStringProperty statusProperty() {
        return status.getReadOnlyProperty();
    }

    /** Whether the status reports a problem, for styling. */
    public ReadOnlyBooleanProperty problemProperty() {
        return problem.getReadOnlyProperty();
    }

    // --- helpers ---

    private void apply(CardSetup newSetup) {
        setup = newSetup;
        background.run(
                "Saving the GitHub card settings",
                () -> {
                    actions.apply(newSetup);
                    return true;
                },
                done -> {},
                failure ->
                        repositoryMessage.set(
                                "Couldn't save the settings. Settings → Open log folder has the"
                                        + " details."));
    }

    private void tokenFailure(Exception failure) {
        tokenMessage.set(
                failure instanceof CardTokenStoreException
                        ? failure.getMessage() + "."
                        : "Something went wrong with the token. Settings → Open log folder has the"
                                + " details.");
    }

    /** "at 15:20" today, otherwise "on Dec 3 at 15:20". */
    private String when(Instant at) {
        ZonedDateTime time = at.atZone(clock.getZone());
        if (time.toLocalDate().equals(LocalDate.now(clock))) {
            return "at " + TIME.format(time);
        }
        return "on " + DAY.format(time) + " at " + TIME.format(time);
    }

    private static String orEmpty(String text) {
        return text == null ? "" : text;
    }

    private static String orDefault(String text, String fallback) {
        return text == null || text.isBlank() ? fallback : text;
    }

    private static String capitalise(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
