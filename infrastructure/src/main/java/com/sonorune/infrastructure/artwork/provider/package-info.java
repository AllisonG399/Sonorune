/**
 * Implementations of the {@code ArtworkProvider} port that download album artwork (ADR 0010):
 * {@link com.sonorune.infrastructure.artwork.provider.HttpArtworkProvider}, guarded by an {@link
 * com.sonorune.infrastructure.artwork.provider.ArtworkUrlPolicy} (HTTPS to allowlisted hosts) that
 * is checked again on every redirect, with timeouts and a size limit enforced while reading.
 */
package com.sonorune.infrastructure.artwork.provider;
