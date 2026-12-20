package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

class ImageValidationServiceTest {

    private final ImageValidationService imageValidationService =
            new ImageValidationService();

    @Test
    void validateImage_whenHtmlDisguisedAsPng_throwsException() {
        // Arrange
        var file = new MockMultipartFile(
                "image",
                "fake.png",
                "image/png",
                "<html>Not an image</html>"
                        .getBytes(StandardCharsets.UTF_8)
        );

        // Act & Assert
        assertThatThrownBy(() -> imageValidationService.validateImage(file))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Файл не является поддерживаемым изображением");
    }

    @Test
    void validateImage_whenValidPng_returnsActualContentType() throws IOException {
        // Arrange
        var image = new BufferedImage(
                1, 1, BufferedImage.TYPE_INT_RGB
        );

        var output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);

        var file = new MockMultipartFile(
                "image",
                "test.png",
                "application/octet-stream",
                output.toByteArray()
        );

        // Act & Assert
        assertThat(imageValidationService.validateImage(file))
                .isEqualTo("image/png");
    }
}