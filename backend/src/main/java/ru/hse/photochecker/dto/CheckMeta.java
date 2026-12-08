package ru.hse.photochecker.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Служебные данные проверки (?meta=true): модель, время, ответ LLM, проверки кодом и метрики. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record CheckMeta(
        String model,
        @JsonProperty("duration_ms") long durationMs,
        @JsonProperty("llm_latency_ms") long llmLatencyMs,
        int attempts,
        @JsonProperty("response_format") String responseFormat,
        @JsonProperty("llm_checks") List<CheckItem> llmChecks,
        @JsonProperty("local_checks") List<CheckItem> localChecks,
        @JsonProperty("local_metrics") Map<String, Number> localMetrics,
        Map<String, String> gateway) {
}
