package ru.hse.photochecker.dto;

import java.util.List;

/** Состояние подключения к LLM для администратора. */
public record LlmStatusDto(String chatUrl, String model, boolean available, boolean modelFound, List<String> models, String error) {
}
