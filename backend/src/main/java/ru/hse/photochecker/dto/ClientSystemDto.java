package ru.hse.photochecker.dto;

import java.time.Instant;

/** Подключённая система в списке и карточке (без хеша секрета). */
public record ClientSystemDto(
        long id,
        String code,
        String name,
        String description,
        String contact,
        boolean active,
        int rateLimitPerMin,
        String secretPrefix,
        Instant secretRotatedAt,
        Instant createdAt,
        Instant updatedAt,
        long requests30d,
        Instant lastRequestAt) {
}
