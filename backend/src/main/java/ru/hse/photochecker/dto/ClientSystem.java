package ru.hse.photochecker.dto;

/** Подключённая система (строка client_system), нужные для проверки доступа поля. */
public record ClientSystem(long id, String code, String name, String secretHash, boolean active, int rateLimitPerMin) {
}
