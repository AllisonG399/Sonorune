package com.sonorune.core.ports;

/**
 * Thrown by a repository when storage fails, for example when the database file can't be opened or
 * a query fails.
 *
 * <p>Implementations wrap their technology-specific exceptions (such as {@code SQLException}) in
 * this one, so the application layer never depends on JDBC. It is unchecked: storage failures are
 * handled in one place, by the code that started the work, which logs them with context.
 */
public class RepositoryException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates an exception for a storage problem detected directly, for example an update that
     * matched no row.
     *
     * @param message what went wrong
     */
    public RepositoryException(String message) {
        super(message);
    }

    /**
     * Creates an exception that wraps the underlying storage error.
     *
     * @param message what was being done, for example {@code "could not save listening event"}
     * @param cause the underlying error
     */
    public RepositoryException(String message, Throwable cause) {
        super(message, cause);
    }
}
