package ru.hse.photochecker.dto;

/** Техническое выполнение запроса (фильтр «Статус» в истории). */
public enum CheckStatus {
    /** Проверка выполнена (вердикт — в overall). */
    SUCCESS,
    /** Сбой: файл не прочитан, LLM недоступна и т. п. */
    ERROR
}
