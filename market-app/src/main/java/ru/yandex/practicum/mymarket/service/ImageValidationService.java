package ru.yandex.practicum.mymarket.service;

import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;

@Service
public class ImageValidationService {
    private static final Set<String> SUPPORTED_FORMATS =
            Set.of("jpeg", "png", "gif", "bmp");

    public String validateImage(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException(
                    "Выберите файл изображения"
            );
        }

        try (var input = new ByteArrayInputStream(bytes)) {
            var image = ImageIO.read(input);

            if (image == null) {
                throw new IllegalArgumentException(
                        "Файл не является поддерживаемым изображением"
                );
            }

            String format = getImageFormat(bytes);

            if (format == null || !SUPPORTED_FORMATS.contains(format)) {
                throw new IllegalArgumentException(
                        "Поддерживаются изображения JPEG, PNG, GIF и BMP"
                );
            }

            return "image/" + format;

        } catch (IOException exception) {
            throw new IllegalArgumentException(
                    "Не удалось прочитать изображение", exception
            );
        }
    }

    private String getImageFormat(byte[] bytes) throws IOException {
        try (var stream = new ByteArrayInputStream(bytes);
             var input = ImageIO.createImageInputStream(stream)) {

            if (input == null) {
                return null;
            }

            var readers = ImageIO.getImageReaders(input);

            if (!readers.hasNext()) {
                return null;
            }

            var reader = readers.next();

            try {
                String format = reader.getFormatName()
                        .toLowerCase(Locale.ROOT);

                return format.equals("jpg") ? "jpeg" : format;
            } finally {
                reader.dispose();
            }
        }
    }
}