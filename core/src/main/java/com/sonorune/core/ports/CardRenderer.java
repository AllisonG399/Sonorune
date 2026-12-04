package com.sonorune.core.ports;

import com.sonorune.core.domain.model.MusicCard;

/**
 * Draws the GitHub music card (ADR 0007). Must be deterministic: the same card always gives the
 * same document, so an unchanged card is never published again.
 */
@FunctionalInterface
public interface CardRenderer {

    /**
     * Draws the card.
     *
     * @param card what to show
     * @return the card as an SVG document
     */
    String render(MusicCard card);
}
