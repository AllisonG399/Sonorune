package com.sonorune.core.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ImageFormatTest {

    // The first bytes of real files; the rest of an image doesn't matter for detection.
    static final byte[] JPEG_START = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10};
    static final byte[] PNG_START = {
        (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13
    };

    @Test
    void recognisesJpeg() {
        assertThat(ImageFormat.detect(JPEG_START)).contains(ImageFormat.JPEG);
    }

    @Test
    void recognisesPng() {
        assertThat(ImageFormat.detect(PNG_START)).contains(ImageFormat.PNG);
    }

    @Test
    void rejectsWebp() {
        // RIFF....WEBP: a real image, but JavaFX can't display it (ADR 0010).
        byte[] webp = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};

        assertThat(ImageFormat.detect(webp)).isEmpty();
    }

    @Test
    void rejectsAnHtmlErrorPageEvenIfItClaimsToBeAnImage() {
        byte[] html = "<!DOCTYPE html><title>404</title>".getBytes(StandardCharsets.US_ASCII);

        assertThat(ImageFormat.detect(html)).isEmpty();
    }

    @Test
    void rejectsSvg() {
        byte[] svg =
                "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.US_ASCII);

        assertThat(ImageFormat.detect(svg)).isEmpty();
    }

    @Test
    void rejectsFilesTooShortToTell() {
        assertThat(ImageFormat.detect(new byte[0])).isEmpty();
        assertThat(ImageFormat.detect(new byte[] {(byte) 0xFF, (byte) 0xD8})).isEmpty(); // 2 of 3
        assertThat(ImageFormat.detect(new byte[] {(byte) 0x89, 'P', 'N', 'G'})).isEmpty(); // 4 of 8
    }

    @Test
    void knowsItsFileExtensionAndMediaType() {
        assertThat(ImageFormat.JPEG.fileExtension()).isEqualTo("jpg");
        assertThat(ImageFormat.JPEG.mediaType()).isEqualTo("image/jpeg");
        assertThat(ImageFormat.PNG.fileExtension()).isEqualTo("png");
        assertThat(ImageFormat.PNG.mediaType()).isEqualTo("image/png");
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> ImageFormat.detect(null)).isInstanceOf(NullPointerException.class);
    }
}
