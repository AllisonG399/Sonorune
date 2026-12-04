/**
 * Filesystem-backed implementation of the {@code ArtworkCache} port (ADR 0010): one file per
 * artwork URL, named by its SHA-256 hash, in the {@code artwork} folder of the data directory.
 */
package com.sonorune.infrastructure.artwork.cache;
