package ru.hse.photochecker.dto;

/** Ответ на создание пользователя и сброс пароля: временный пароль показывается один раз. */
public record UserWithPasswordDto(UserDto user, String temporaryPassword) {
}
