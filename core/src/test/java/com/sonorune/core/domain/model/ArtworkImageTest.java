package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ArtworkImageTest {

    private static final byte[] JPEG = ImageFormatTest.JPEG_START;
    private static final byte[] PNG = ImageFormatTest.PNG_START;

    @Test
    void wrapsAJpeg() {
        ArtworkImage image = ArtworkImage.fromBytes(JPEG).orElseThrow();

        assertThat(image.format()).isEqualTo(ImageFormat.JPEG);
        assertThat(image.bytes()).isEqualTo(JPEG);
        assertThat(image.size()).isEqualTo(JPEG.length);
    }

    @Test
    void wrapsAPng() {
        assertThat(ArtworkImage.fromBytes(PNG).map(ArtworkImage::format)).contains(ImageFormat.PNG);
    }

    @Test
    void refusesBytesThatAreNotAJpegOrPng() {
        byte[] html = "<html>Not found</html>".getBytes(StandardCharsets.US_ASCII);

        assertThat(ArtworkImage.fromBytes(html)).isEmpty();
        assertThat(ArtworkImage.fromBytes(new byte[0])).isEmpty();
    }

    @Test
    void cannotBeChangedThroughTheArrayItWasCreatedFrom() {
        byte[] original = JPEG.clone();
        ArtworkImage image = ArtworkImage.fromBytes(original).orElseThrow();

        original[3] = 42; // the caller keeps changing its array

        assertThat(image.bytes()).isEqualTo(JPEG);
    }

    @Test
    void cannotBeChangedThroughTheArrayItReturns() {
        ArtworkImage image = ArtworkImage.fromBytes(JPEG).orElseThrow();

        image.bytes()[3] = 42;

        assertThat(image.bytes()).isEqualTo(JPEG);
    }

    @Test
    void imagesWithTheSameContentAreEqual() {
        ArtworkImage first = ArtworkImage.fromBytes(JPEG.clone()).orElseThrow();
        ArtworkImage second = ArtworkImage.fromBytes(JPEG.clone()).orElseThrow();

        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
        assertThat(first).isNotEqualTo(ArtworkImage.fromBytes(PNG).orElseThrow());
    }

    @Test
    void toStringDescribesWithoutPrintingTheBytes() {
        assertThat(ArtworkImage.fromBytes(JPEG).orElseThrow())
                .hasToString("ArtworkImage[JPEG, " + JPEG.length + " bytes]");
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> ArtworkImage.fromBytes(null))
                .isInstanceOf(NullPointerException.class);
    }
}
