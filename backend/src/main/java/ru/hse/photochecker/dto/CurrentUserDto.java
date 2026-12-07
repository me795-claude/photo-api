package ru.hse.photochecker.dto;

/** Ответ /api/auth/me и /api/auth/login. */
public record CurrentUserDto(long id, String login, String fullName, Role role, boolean mustChangePassword) {

    public static CurrentUserDto of(SessionUser u) {
        return new CurrentUserDto(u.id(), u.login(), u.fullName(), u.role(), u.mustChangePassword());
    }
}
