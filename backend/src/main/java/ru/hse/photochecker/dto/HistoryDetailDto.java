package ru.hse.photochecker.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Карточка запроса: итог, ответ LLM и проверок кодом по отдельности, служебные данные. */
public record HistoryDetailDto(
        UUID id,
        Instant createdAt,
        Instant finishedAt,
        Integer durationMs,
        Long systemId,
        String systemCode,
        String systemName,
        CheckSource source,
        CheckStatus status,
        String overall,
        List<CheckItem> checks,
        Object llmChecks,
        Object localChecks,
        String errorMessage,
        boolean photoAvailable,
        boolean photoExpired,
        String photoSha256,
        String fileName,
        Long fileSize,
        String contentType,
        String llmModel,
        String llmRequestId,
        String clientIp) {
}
