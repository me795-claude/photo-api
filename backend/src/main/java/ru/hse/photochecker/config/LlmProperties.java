package ru.hse.photochecker.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Подключение к LLM (префикс llm): OpenAI-совместимый chat/completions — внутренний шлюз
 * (по умолчанию https://llm-api.hse.ru/v1/chat/completions) или Open WebUI (/api/chat/completions).
 */
@ConfigurationProperties(prefix = "llm")
public record LlmProperties(
        String baseUrl,
        String chatPath,
        String modelsPath,
        String apiKey,
        String model,
        /** Потоковый ответ (SSE): шлюз без потока рвёт соединение примерно через 30 с. */
        boolean stream,
        boolean verifySsl,
        /** Таймаут одного HTTP-запроса к LLM. */
        Duration requestTimeout,
        double temperature,
        int maxTokens,
        Integer seed,
        /** json_schema | json_object | none; при отказе модели — автоматический откат. */
        String responseFormat,
        /** Повторы при ответе не по схеме, 429 и 5xx. */
        int maxRetries,
        /** Дополнительные поля запроса в JSON, например {"chat_template_kwargs":{"enable_thinking":false}}. */
        String extraParams,
        /** Путь к файлу системного промпта; пусто — встроенный prompt/system.txt. */
        String systemPromptFile) {

    public String chatUrl() {
        return trimSlash(baseUrl) + chatPath;
    }

    public String modelsUrl() {
        return trimSlash(baseUrl) + modelsPath;
    }

    private static String trimSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
