/**
 * Interfaces (ports) that the application layer depends on and the infrastructure layer implements:
 * the repositories for artists, albums, tracks, and listening events, and later the artwork
 * provider and artwork cache.
 *
 * <p>Ports use only domain types. Implementations wrap technology-specific failures (for example
 * {@code SQLException}) in {@link com.sonorune.core.ports.RepositoryException}.
 */
package com.sonorune.core.ports;
