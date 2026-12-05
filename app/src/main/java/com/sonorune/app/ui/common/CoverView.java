package com.sonorune.app.ui.common;

import java.nio.file.Path;
import java.util.Objects;
import javafx.beans.value.ObservableValue;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A square album cover in the "record sleeve" style of ADR 0011: small rounded corners and a
 * hairline edge (styled by {@code .cover} in {@code app.css}), with a drawn {@code ♫} placeholder
 * while there is no image. No placeholder image is bundled.
 *
 * <p>The image is decoded in the background, at twice the displayed size so it stays sharp on
 * high-resolution screens without keeping the full download in memory.
 */
public final class CoverView extends StackPane {

    private static final Logger LOG = LoggerFactory.getLogger(CoverView.class);
    private static final double CORNER_RADIUS = 4;
    private static final double DECODE_SCALE = 2;

    private final double size;
    private final ImageView imageView = new ImageView();
    private final Label placeholder = new Label("♫");

    /**
     * Creates a cover that follows {@code file}.
     *
     * @param size the width and height in pixels
     * @param file the cover image file, or null for the placeholder; read on the JavaFX Application
     *     Thread
     * @throws NullPointerException if {@code file} is null
     */
    public CoverView(double size, ObservableValue<Path> file) {
        Objects.requireNonNull(file, "file must not be null");
        this.size = size;
        getStyleClass().add("cover");
        setMinSize(size, size);
        setPrefSize(size, size);
        setMaxSize(size, size);

        imageView.setFitWidth(size);
        imageView.setFitHeight(size);
        imageView.setPreserveRatio(true);
        imageView.setSmooth(true);
        Rectangle clip = new Rectangle(size, size);
        clip.setArcWidth(CORNER_RADIUS * 2);
        clip.setArcHeight(CORNER_RADIUS * 2);
        imageView.setClip(clip);

        placeholder.getStyleClass().add("cover-placeholder");
        placeholder.setStyle("-fx-font-size: " + Math.round(size * 0.4) + "px;");

        getChildren().addAll(placeholder, imageView);
        show(file.getValue());
        file.addListener((observable, oldFile, newFile) -> show(newFile));
    }

    private void show(Path file) {
        if (file == null) {
            imageView.setImage(null);
            placeholder.setVisible(true);
            return;
        }
        double decodeSize = size * DECODE_SCALE;
        Image image = new Image(file.toUri().toString(), decodeSize, decodeSize, true, true, true);
        imageView.setImage(image);
        placeholder.setVisible(true); // until the background decoding has finished
        ImageLoading.whenLoaded(
                image,
                loaded -> {
                    if (imageView.getImage() == loaded) { // not replaced by a newer cover meanwhile
                        placeholder.setVisible(false);
                    }
                });
        image.errorProperty()
                .addListener(
                        (observable, wasError, isError) -> {
                            if (isError && imageView.getImage() == image) {
                                LOG.warn(
                                        "Couldn't show the cover {}",
                                        file.getFileName(),
                                        image.getException());
                                imageView.setImage(null);
                                placeholder.setVisible(true);
                            }
                        });
    }
}
