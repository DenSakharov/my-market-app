package ru.yandex.practicum.mymarket.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class ImageStorageService {
    private static final Set<String> SUPPORTED_FORMATS =
            Set.of("jpeg", "png", "gif", "bmp");

    private final Path uploadDirectory;

    public ImageStorageService(@Value("${app.upload-dir:uploads}") String uploadDir) {
        this.uploadDirectory = Path.of(uploadDir).toAbsolutePath().normalize();
    }

    public String save(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Выберите файл изображения");
        }

        try {
            var image = ImageIO.read(file.getInputStream());
            if (image == null) {
                throw new IllegalArgumentException(
                        "Файл не является поддерживаемым изображением"
                );
            }

            String format = ImageIO.getImageReaders(ImageIO.createImageInputStream(
                    file.getInputStream()
            )).hasNext()
                    ? getImageFormat(file)
                    : null;

            if (format == null || !SUPPORTED_FORMATS.contains(format)) {
                throw new IllegalArgumentException(
                        "Поддерживаются изображения JPEG, PNG, GIF и BMP"
                );
            }

            Files.createDirectories(uploadDirectory);

            String extension = format.equals("jpeg") ? "jpg" : format;
            String filename = UUID.randomUUID() + "." + extension;
            Path destination = uploadDirectory.resolve(filename).normalize();

            if (!destination.startsWith(uploadDirectory)) {
                throw new IllegalArgumentException("Некорректный файл");
            }

            file.transferTo(destination);
            return "/uploads/" + filename;
        } catch (IOException exception) {
            throw new IllegalStateException("Не удалось сохранить изображение", exception);
        }
    }

    private String getImageFormat(MultipartFile file) throws IOException {
        try (var input = ImageIO.createImageInputStream(file.getInputStream())) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return null;
            }

            String format = readers.next().getFormatName().toLowerCase(Locale.ROOT);
            return format.equals("jpg") ? "jpeg" : format;
        }
    }
}