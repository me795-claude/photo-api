package ru.hse.photochecker.dto;

import java.time.Instant;

/** Пользователь в списке и карточке (без хеша пароля). */
public record UserDto(
        long id,
        String login,
        String fullName,
        Role role,
        boolean active,
        boolean mustChangePassword,
        Instant lockedUntil,
        Instant createdAt,
        Instant lastLoginAt) {

    public static UserDto of(AppUser u) {
        return new UserDto(u.id(), u.login(), u.fullName(), u.role(), u.active(), u.mustChangePassword(),
                u.lockedUntil(), u.createdAt(), u.lastLoginAt());
    }
}
