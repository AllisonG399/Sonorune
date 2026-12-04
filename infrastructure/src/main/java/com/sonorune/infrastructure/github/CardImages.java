package com.sonorune.infrastructure.github;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Shrinks images before they are embedded in the card, so the SVG stays small: covers become square
 * JPEGs, the logo a PNG that keeps its transparency.
 *
 * <p>Images come from Sonorune's own artwork cache (checked to be JPEG or PNG, ADR 0010) and its
 * own logo. An image that can't be read is reported as empty, so the card shows its placeholder.
 */
final class CardImages {

    private static final Logger LOG = LoggerFactory.getLogger(CardImages.class);

    private CardImages() {}

    /**
     * Shrinks a cover to a square JPEG, cropping the middle if it isn't square.
     *
     * @param image the cover file's bytes
     * @param size the width and height in pixels
     * @return a {@code data:image/jpeg;base64,…} URI, or empty if the image can't be read
     */
    static Optional<String> coverDataUri(byte[] image, int size) {
        return read(image)
                .map(source -> scaleSquare(source, size, BufferedImage.TYPE_INT_RGB))
                .flatMap(scaled -> encode(scaled, "jpg"))
                .map(
                        bytes ->
                                "data:image/jpeg;base64,"
                                        + Base64.getEncoder().encodeToString(bytes));
    }

    /**
     * Shrinks the logo to a square PNG with transparency.
     *
     * @param image the logo file's bytes
     * @param size the width and height in pixels
     * @return a {@code data:image/png;base64,…} URI, or empty if the image can't be read
     */
    static Optional<String> logoDataUri(byte[] image, int size) {
        return read(image)
                .map(source -> scaleSquare(source, size, BufferedImage.TYPE_INT_ARGB))
                .flatMap(scaled -> encode(scaled, "png"))
                .map(bytes -> "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes));
    }

    private static Optional<BufferedImage> read(byte[] image) {
        try {
            return Optional.ofNullable(ImageIO.read(new ByteArrayInputStream(image)));
        } catch (IOException | RuntimeException e) {
            LOG.warn("Couldn't read an image for the GitHub card; using the placeholder", e);
            return Optional.empty();
        }
    }

    /** Scales the middle square of {@code source} to {@code size} × {@code size}. */
    private static BufferedImage scaleSquare(BufferedImage source, int size, int type) {
        int side = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - side) / 2;
        int y = (source.getHeight() - side) / 2;
        BufferedImage target = new BufferedImage(size, size, type);
        Graphics2D g = target.createGraphics();
        try {
            g.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.drawImage(source, 0, 0, size, size, x, y, x + side, y + side, null);
        } finally {
            g.dispose();
        }
        return target;
    }

    private static Optional<byte[]> encode(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(image, format, out)) {
                LOG.warn("No {} encoder available for the GitHub card", format);
                return Optional.empty();
            }
            return Optional.of(out.toByteArray());
        } catch (IOException e) {
            LOG.warn("Couldn't encode an image for the GitHub card", e);
            return Optional.empty();
        }
    }
}
