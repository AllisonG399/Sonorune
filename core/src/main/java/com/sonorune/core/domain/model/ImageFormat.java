package com.sonorune.core.domain.model;

import java.util.Objects;
import java.util.Optional;

/**
 * The image formats Sonorune accepts for album artwork: JPEG and PNG (ADR 0010).
 *
 * <p>A format is recognised by the file's first bytes, its <em>magic bytes</em>, never by a
 * server's {@code Content-Type} header or the URL's file extension, because both can be wrong or
 * misleading. For example, a server can answer an artwork URL with an HTML error page labelled
 * {@code image/jpeg}.
 */
public enum ImageFormat {

    /** JPEG: starts with {@code FF D8 FF}. */
    JPEG("jpg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),

    /** PNG: starts with the 8-byte signature {@code 89 50 4E 47 0D 0A 1A 0A}. */
    PNG("png", "image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});

    private final String fileExtension;
    private final String mediaType;
    private final byte[] magic;

    ImageFormat(String fileExtension, String mediaType, byte[] magic) {
        this.fileExtension = fileExtension;
        this.mediaType = mediaType;
        this.magic = magic;
    }

    /**
     * Recognises the format of an image from its first bytes.
     *
     * @param bytes the start of the file (or the whole file)
     * @return the format, or empty if the bytes aren't a JPEG or PNG
     * @throws NullPointerException if {@code bytes} is null
     */
    public static Optional<ImageFormat> detect(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes must not be null");
        for (ImageFormat format : values()) {
            if (format.matches(bytes)) {
                return Optional.of(format);
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the file extension used in the artwork cache, without the dot.
     *
     * @return {@code jpg} or {@code png}
     */
    public String fileExtension() {
        return fileExtension;
    }

    /**
     * Returns the media type, for example for embedding the image in the GitHub card (ADR 0007).
     *
     * @return {@code image/jpeg} or {@code image/png}
     */
    public String mediaType() {
        return mediaType;
    }

    private boolean matches(byte[] bytes) {
        if (bytes.length < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if (bytes[i] != magic[i]) {
                return false;
            }
        }
        return true;
    }
}
