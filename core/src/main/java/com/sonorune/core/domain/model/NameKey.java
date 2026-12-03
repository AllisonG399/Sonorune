package com.sonorune.core.domain.model;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A normalized form of a name (artist, track title, or album title), used to decide whether two
 * names refer to the same thing.
 *
 * <p>Two names produce equal keys when they differ only in letter case, surrounding whitespace,
 * repeated inner whitespace, or Unicode composition. For example, {@code "Bad At Love"} and {@code
 * "bad at love "} produce the same key.
 *
 * <p>A key is only for matching. The text shown to the user is stored separately, exactly as it was
 * first seen.
 *
 * @param value the normalized text; never blank
 */
public record NameKey(String value) {

    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+");

    /**
     * Normalizes {@code value}, so every {@code NameKey} is normalized no matter how it was
     * created.
     *
     * @throws NullPointerException if {@code value} is null
     * @throws IllegalArgumentException if {@code value} is empty or only whitespace
     */
    public NameKey {
        Objects.requireNonNull(value, "name must not be null");
        value = normalize(value);
        if (value.isEmpty()) {
            throw new IllegalArgumentException("name must not be blank");
        }
    }

    /**
     * Creates the matching key for a name.
     *
     * @param name the name as received, for example {@code "Bad At Love"}
     * @return the normalized key
     * @throws NullPointerException if {@code name} is null
     * @throws IllegalArgumentException if {@code name} is empty or only whitespace
     */
    public static NameKey of(String name) {
        return new NameKey(name);
    }

    private static String normalize(String text) {
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        String collapsed = WHITESPACE_RUN.matcher(composed.strip()).replaceAll(" ");
        return collapsed.toLowerCase(Locale.ROOT);
    }
}
