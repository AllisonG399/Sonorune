package com.sonorune.core.domain.model;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * A downloaded album cover: the image file's bytes and its format (ADR 0010).
 *
 * <p>An {@code ArtworkImage} always holds a real JPEG or PNG: the bytes are checked against their
 * {@link ImageFormat} when it is created.
 *
 * <p>This is a class, not a record. A record holding a {@code byte[]} would compare arrays by
 * identity in {@code equals}, print them uselessly in {@code toString}, and hand out the internal
 * array, so anyone could change the "immutable" image. Here the bytes are copied in and out, and
 * equality compares contents.
 */
public final class ArtworkImage {

    private final byte[] bytes;
    private final ImageFormat format;

    private ArtworkImage(byte[] bytes, ImageFormat format) {
        this.bytes = bytes;
        this.format = format;
    }

    /**
     * Checks downloaded bytes and wraps them if they are a JPEG or PNG.
     *
     * @param bytes the downloaded file; copied, so later changes to the array don't matter
     * @return the image, or empty if the bytes aren't a JPEG or PNG
     * @throws NullPointerException if {@code bytes} is null
     */
    public static Optional<ArtworkImage> fromBytes(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes must not be null");
        return ImageFormat.detect(bytes).map(format -> new ArtworkImage(bytes.clone(), format));
    }

    /**
     * Returns a copy of the image file's bytes.
     *
     * @return the bytes; changing the returned array doesn't change this image
     */
    public byte[] bytes() {
        return bytes.clone();
    }

    /**
     * Returns the image's format.
     *
     * @return {@link ImageFormat#JPEG} or {@link ImageFormat#PNG}
     */
    public ImageFormat format() {
        return format;
    }

    /**
     * Returns the size of the image file.
     *
     * @return the number of bytes
     */
    public int size() {
        return bytes.length;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ArtworkImage image
                && format == image.format
                && Arrays.equals(bytes, image.bytes);
    }

    @Override
    public int hashCode() {
        return 31 * format.hashCode() + Arrays.hashCode(bytes);
    }

    /** Describes the image without printing its bytes. */
    @Override
    public String toString() {
        return "ArtworkImage[" + format + ", " + bytes.length + " bytes]";
    }
}
