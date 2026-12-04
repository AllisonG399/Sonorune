/**
 * Interfaces (ports) that the application layer depends on and the infrastructure layer implements:
 * the repositories for artists, albums, tracks, and listening events, and the artwork provider
 * (downloading) and artwork cache (storing), which are separate interfaces (ADR 0010).
 *
 * <p>Ports use only domain types and the JDK. Repository implementations wrap technology-specific
 * failures (for example {@code SQLException}) in {@link
 * com.sonorune.core.ports.RepositoryException}.
 */
package com.sonorune.core.ports;
