package com.sonorune.app.ui.common;

import java.util.Objects;
import java.util.function.Consumer;
import javafx.scene.image.Image;

/** Helpers for images that JavaFX decodes in the background. */
public final class ImageLoading {

    private ImageLoading() {}

    /**
     * Runs {@code action} once {@code image} has finished loading without an error, or at once if
     * it already has. Nothing runs for an image that fails.
     *
     * @param image an image that may still be loading
     * @param action what to do with the loaded image; runs on the JavaFX Application Thread
     * @throws NullPointerException if an argument is null
     */
    public static void whenLoaded(Image image, Consumer<Image> action) {
        Objects.requireNonNull(image, "image must not be null");
        Objects.requireNonNull(action, "action must not be null");
        if (image.getProgress() >= 1) {
            if (!image.isError()) {
                action.accept(image);
            }
            return;
        }
        image.progressProperty()
                .addListener(
                        (observable, oldProgress, progress) -> {
                            if (progress.doubleValue() >= 1 && !image.isError()) {
                                action.accept(image);
                            }
                        });
    }
}
