package ru.hse.photochecker.dto;

/** Система в фильтре истории (доступно и наблюдателю). */
public record SystemOptionDto(long id, String code, String name, boolean active) {
}
