package ru.hse.photochecker.dto;

import java.io.Serializable;

/** Пользователь, вошедший в веб-интерфейс; хранится в сессии как principal. */
public record SessionUser(long id, String login, String fullName, Role role, boolean mustChangePassword)
        implements Serializable {

    public static SessionUser of(AppUser u) {
        return new SessionUser(u.id(), u.login(), u.fullName(), u.role(), u.mustChangePassword());
    }
}
