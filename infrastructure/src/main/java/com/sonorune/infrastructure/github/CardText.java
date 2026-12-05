package com.sonorune.infrastructure.github;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Makes text from web pages safe and short enough for the SVG card.
 *
 * <p>Song details come from the pages Web Scrobbler reads, so nothing in them is trusted: XML
 * special characters are escaped, characters XML can't contain at all (most control characters) are
 * removed, and long text is cut by Unicode code points, never inside an emoji.
 */
final class CardText {

    static final String ELLIPSIS = "...";

    private CardText() {}

    /**
     * Prepares text for an SVG text node or attribute: removes characters XML forbids, truncates,
     * then escapes.
     *
     * @param value the raw text
     * @param maxCodePoints the longest text to show, including the ellipsis
     * @return escaped text of at most {@code maxCodePoints} characters (before escaping)
     */
    static String forSvg(String value, int maxCodePoints) {
        return escape(truncate(removeInvalidXml(value), maxCodePoints));
    }

    /**
     * Cuts text to {@code max} code points, ending in {@value #ELLIPSIS} when shortened.
     *
     * @param value the text
     * @param max the longest result, in code points; at least 4
     * @return the text, or its first {@code max − 3} code points plus {@value #ELLIPSIS}
     */
    static String truncate(String value, int max) {
        if (max < ELLIPSIS.length() + 1) {
            throw new IllegalArgumentException("max must be at least 4, not " + max);
        }
        String stripped = value.strip();
        if (stripped.codePointCount(0, stripped.length()) <= max) {
            return stripped;
        }
        int end = stripped.offsetByCodePoints(0, max - ELLIPSIS.length());
        return stripped.substring(0, end).stripTrailing() + ELLIPSIS;
    }

    /**
     * Escapes the five XML special characters, for text and for attribute values.
     *
     * @param value the text
     * @return the escaped text
     */
    static String escape(String value) {
        StringBuilder out = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&apos;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * Removes characters that XML 1.0 doesn't allow (control characters other than tab, line feed,
     * and carriage return; unpaired surrogates; U+FFFE and U+FFFF). One of them would make the
     * whole card unreadable.
     *
     * @param value the text
     * @return the text without them
     */
    static String removeInvalidXml(String value) {
        StringBuilder out = new StringBuilder(value.length());
        value.codePoints().filter(CardText::isValidXml).forEach(out::appendCodePoint);
        return out.toString();
    }

    /**
     * The YouTube Music search for a song (ADR 0007), not yet escaped for the SVG.
     *
     * @param title the song title
     * @param artist the artist
     * @return the search URL
     */
    static String youTubeMusicSearch(String title, String artist) {
        return "https://music.youtube.com/search?q="
                + URLEncoder.encode(title + " " + artist, StandardCharsets.UTF_8);
    }

    private static boolean isValidXml(int codePoint) {
        return codePoint == 0x9
                || codePoint == 0xA
                || codePoint == 0xD
                || (codePoint >= 0x20 && codePoint <= 0xD7FF)
                || (codePoint >= 0xE000 && codePoint <= 0xFFFD)
                || (codePoint >= 0x10000 && codePoint <= 0x10FFFF);
    }
}
