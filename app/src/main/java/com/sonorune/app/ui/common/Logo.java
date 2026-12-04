package com.sonorune.app.ui.common;

import java.net.URL;
import java.util.Optional;
import javafx.scene.image.Image;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sonorune's logo mark (ADR 0011), read from one replaceable file, {@value #RESOURCE}: a square,
 * transparent PNG, 512 × 512 or larger. Until that file exists, the header shows the wordmark alone
 * and the window keeps the default icon.
 */
public final class Logo {

    /** Where the logo lives on the classpath. */
    public static final String RESOURCE = "/images/logo.png";

    private static final Logger LOG = LoggerFactory.getLogger(Logo.class);

    private Logo() {}

    /**
     * Starts loading the logo in the background, decoded at {@code size} pixels square.
     *
     * @param size the size to decode at; use twice the displayed size for sharp high-resolution
     *     screens
     * @return the image, possibly still loading; empty if the file isn't there (yet). A file that
     *     isn't a readable image is logged and ends up with {@link Image#isError()} set.
     */
    public static Optional<Image> load(double size) {
        URL url = Logo.class.getResource(RESOURCE);
        if (url == null) {
            LOG.debug("No logo at {}; showing the wordmark alone", RESOURCE);
            return Optional.empty();
        }
        Image image = new Image(url.toExternalForm(), size, size, true, true, true);
        image.errorProperty()
                .addListener(
                        (observable, wasError, isError) -> {
                            if (isError) {
                                LOG.warn(
                                        "The logo at {} isn't a readable image",
                                        RESOURCE,
                                        image.getException());
                            }
                        });
        return Optional.of(image);
    }
}
