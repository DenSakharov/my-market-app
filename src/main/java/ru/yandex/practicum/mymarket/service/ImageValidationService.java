package ru.yandex.practicum.mymarket.service;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;

@Service
public class ImageValidationService {
    private static final Set<String> SUPPORTED_FORMATS =
            Set.of("jpeg", "png", "gif", "bmp");

    public String validateImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(
                    "Выберите файл изображения"
            );
        }

        try (var input = file.getInputStream()) {
            var image = ImageIO.read(input);

            if (image == null) {
                throw new IllegalArgumentException(
                        "Файл не является поддерживаемым изображением"
                );
            }

            String format = getImageFormat(file);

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

    private String getImageFormat(MultipartFile file) throws IOException {
        try (var stream = file.getInputStream();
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