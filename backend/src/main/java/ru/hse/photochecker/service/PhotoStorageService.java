package ru.hse.photochecker.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import ru.hse.photochecker.config.CheckProperties;

/**
 * Фото из запросов внешних систем — в томе Docker (ТЗ, 11): {каталог}/гггг/мм/дд/{requestId}.{расширение}.
 * В истории хранится относительный путь. Срок хранения и очистка — этап 4.
 * Читать фото можно только по пути из истории и только внутри каталога хранения.
 */
@Service
public class PhotoStorageService {

    private static final Logger log = LoggerFactory.getLogger(PhotoStorageService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy/MM/dd").withZone(ZoneOffset.UTC);

    private final Path root;

    public PhotoStorageService(CheckProperties props) {
        String dir = props.photoStorageDir();
        this.root = dir == null || dir.isBlank() ? null : Path.of(dir).toAbsolutePath().normalize();
    }

    /** Сохраняет исходный файл; null — хранение отключено или запись не удалась (проверка при этом не прерывается). */
    public String store(UUID requestId, byte[] data, String format, Instant at) {
        if (root == null) {
            return null;
        }
        String ext = switch (format) {
            case "png" -> "png";
            case "webp" -> "webp";
            default -> "jpg";
        };
        String relative = DAY.format(at) + "/" + requestId + "." + ext;
        try {
            Path file = root.resolve(relative);
            Files.createDirectories(file.getParent());
            Files.write(file, data);
            return relative;
        } catch (IOException e) {
            log.warn("Фото запроса {} не сохранено в {}: {}", requestId, root, e.toString());
            return null;
        }
    }

    /** Файл фото по пути из истории; пусто — хранение отключено, срок истёк или файл удалён. */
    public java.util.Optional<Path> resolve(String relative) {
        if (root == null || relative == null || relative.isBlank()) {
            return java.util.Optional.empty();
        }
        Path file = root.resolve(relative).normalize();
        if (!file.startsWith(root) || !Files.isRegularFile(file)) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(file);
    }
}
