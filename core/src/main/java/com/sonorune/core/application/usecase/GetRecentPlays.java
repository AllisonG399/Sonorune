package com.sonorune.core.application.usecase;

import com.sonorune.core.domain.model.RecentPlay;
import com.sonorune.core.ports.ListeningEventRepository;
import com.sonorune.core.ports.RepositoryException;
import java.util.List;
import java.util.Objects;

/**
 * Reads the "recently played" list: the {@value #COUNT} most recent plays, newest first.
 *
 * <p>This is the UI's only way to read the listening history, so the presentation layer never sees
 * a repository, and the number of plays shown is decided here, in one place.
 */
public final class GetRecentPlays {

    /** How many plays the "recently played" list shows. */
    public static final int COUNT = 5;

    private final ListeningEventRepository repository;

    /**
     * Creates the use case.
     *
     * @param repository where plays are stored
     * @throws NullPointerException if {@code repository} is null
     */
    public GetRecentPlays(ListeningEventRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    /**
     * Returns the most recent plays.
     *
     * <p>Blocks while it reads storage: never call it on the JavaFX Application Thread.
     *
     * @return up to {@value #COUNT} plays, ordered by when they started, newest first; empty if
     *     nothing has been played yet
     * @throws RepositoryException if the history can't be read. It is not turned into an empty
     *     list, because "nothing played yet" would then be shown when the truth is that the history
     *     couldn't be read.
     */
    public List<RecentPlay> execute() {
        return repository.findMostRecent(COUNT);
    }
}
