package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageValidationServiceTest {

    private final ImageValidationService imageValidationService =
            new ImageValidationService();

    @Test
    void validateImage_whenInvalidImage_throwsException() {
        var bytes = "<html>Not an image</html>"
                .getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> imageValidationService.validateImage(bytes))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Файл не является поддерживаемым изображением");
    }

    @Test
    void validateImage_whenValidPng_returnsActualContentType() throws IOException {
        var image = new BufferedImage(
                1, 1, BufferedImage.TYPE_INT_RGB
        );

        var output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);

        assertThat(imageValidationService.validateImage(output.toByteArray()))
                .isEqualTo("image/png");
    }
}