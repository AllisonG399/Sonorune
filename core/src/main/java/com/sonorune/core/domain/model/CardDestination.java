package com.sonorune.core.domain.model;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Where the GitHub music card is published (ADR 0007): a file in a repository, on a branch.
 *
 * <p>Every part is checked, because each ends up in a GitHub API address: nothing like {@code ..},
 * a leading slash, or other characters can steer the request somewhere else.
 *
 * @param owner the user or organisation that owns the repository, for example {@code AllisonG399}
 * @param repository the repository's name, for example {@code AllisonG399}
 * @param path the file inside it, for example {@code assets/currently-listening.svg}
 * @param branch the branch to commit to, for example {@code main}
 */
public record CardDestination(String owner, String repository, String path, String branch) {

    /** Where the original card lived. */
    public static final String DEFAULT_PATH = "assets/currently-listening.svg";

    /** The usual default branch. */
    public static final String DEFAULT_BRANCH = "main";

    // GitHub's rules: owners are 1–39 letters, digits, or single hyphens inside.
    private static final Pattern OWNER =
            Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?");
    private static final Pattern REPOSITORY = Pattern.compile("[A-Za-z0-9._-]{1,100}");
    private static final Pattern PATH_PART = Pattern.compile("[A-Za-z0-9._ -]{1,255}");
    private static final Pattern BRANCH = Pattern.compile("[A-Za-z0-9._/-]{1,255}");

    /**
     * Validates the destination; surrounding whitespace is removed.
     *
     * @throws NullPointerException if an argument is null
     * @throws IllegalArgumentException if a part isn't a valid GitHub name or path
     */
    public CardDestination {
        owner = Objects.requireNonNull(owner, "owner must not be null").strip();
        repository = Objects.requireNonNull(repository, "repository must not be null").strip();
        path = Objects.requireNonNull(path, "path must not be null").strip();
        branch = Objects.requireNonNull(branch, "branch must not be null").strip();
        if (!OWNER.matcher(owner).matches()) {
            throw new IllegalArgumentException("not a GitHub user or organisation name: " + owner);
        }
        if (!REPOSITORY.matcher(repository).matches()
                || repository.equals(".")
                || repository.equals("..")) {
            throw new IllegalArgumentException("not a GitHub repository name: " + repository);
        }
        if (!isValidPath(path)) {
            throw new IllegalArgumentException(
                    "not a file path inside the repository, such as assets/card.svg: " + path);
        }
        if (!BRANCH.matcher(branch).matches()
                || branch.startsWith("/")
                || branch.endsWith("/")
                || branch.contains("//")
                || branch.contains("..")) {
            throw new IllegalArgumentException("not a branch name: " + branch);
        }
    }

    /**
     * A destination with the default path and branch.
     *
     * @param owner the repository's owner
     * @param repository the repository's name
     * @return the destination
     */
    public static CardDestination of(String owner, String repository) {
        return new CardDestination(owner, repository, DEFAULT_PATH, DEFAULT_BRANCH);
    }

    /** "owner/repository/path on branch", for messages and the log. */
    @Override
    public String toString() {
        return owner + "/" + repository + "/" + path + " on " + branch;
    }

    private static boolean isValidPath(String path) {
        if (path.startsWith("/") || path.endsWith("/")) {
            return false;
        }
        for (String part : path.split("/", -1)) {
            if (!PATH_PART.matcher(part).matches() || part.equals(".") || part.equals("..")) {
                return false;
            }
        }
        return true;
    }
}
