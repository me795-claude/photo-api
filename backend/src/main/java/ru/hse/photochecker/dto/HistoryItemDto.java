package ru.hse.photochecker.dto;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Строка таблицы истории и выгрузки. */
public record HistoryItemDto(
        UUID id,
        Instant createdAt,
        Long systemId,
        String systemCode,
        String systemName,
        CheckSource source,
        CheckStatus status,
        String overall,
        Integer durationMs,
        String fileName,
        Long fileSize,
        String errorMessage,
        @JsonIgnore String failedTypesCsv,
        boolean hasPhoto) {

    /** Коды непройденных требований в порядке проверки. */
    @JsonProperty("failedTypes")
    public List<String> failedTypes() {
        return failedTypesCsv == null || failedTypesCsv.isBlank() ? List.of() : Arrays.asList(failedTypesCsv.split(","));
    }
}
