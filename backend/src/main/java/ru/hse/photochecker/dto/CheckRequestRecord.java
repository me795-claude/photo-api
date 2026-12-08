package ru.hse.photochecker.dto;

import java.time.Instant;
import java.util.UUID;

/** Строка истории check_request. */
public record CheckRequestRecord(
        UUID id,
        Long clientSystemId,
        CheckSource source,
        Instant createdAt,
        Instant finishedAt,
        Integer durationMs,
        CheckStatus status,
        String overall,
        JsonText checks,
        JsonText llmChecks,
        JsonText localChecks,
        String errorMessage,
        String photoRef,
        String photoSha256,
        String fileName,
        Long fileSize,
        String contentType,
        String llmModel,
        String llmRequestId,
        String clientIp) {
}
