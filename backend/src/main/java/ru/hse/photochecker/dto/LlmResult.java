package ru.hse.photochecker.dto;

import java.util.List;
import java.util.Map;

/** Ответ LLM после разбора: 9 пунктов и служебные данные запроса. */
public record LlmResult(
        List<CheckItem> checks,
        String model,
        int attempts,
        String responseFormat,
        boolean stream,
        long latencyMs,
        Map<String, String> gateway) {

    public String requestId() {
        return gateway.get("x-request-id");
    }
}
