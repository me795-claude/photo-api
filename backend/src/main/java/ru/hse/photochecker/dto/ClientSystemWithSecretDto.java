package ru.hse.photochecker.dto;

/** Система и только что выпущенный секрет — показывается администратору один раз. */
public record ClientSystemWithSecretDto(ClientSystemDto system, String secret) {
}
