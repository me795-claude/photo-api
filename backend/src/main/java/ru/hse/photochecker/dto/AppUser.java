package ru.hse.photochecker.dto;

import java.time.Instant;

/** Строка таблицы app_user. */
public record AppUser(
        Long id,
        String login,
        String fullName,
        String passwordHash,
        Role role,
        boolean mustChangePassword,
        boolean active,
        int failedAttempts,
        Instant lockedUntil,
        Instant createdAt,
        Long createdBy,
        Instant lastLoginAt) {
}
