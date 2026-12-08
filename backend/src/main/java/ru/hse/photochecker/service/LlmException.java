package ru.hse.photochecker.service;

import java.util.Map;

/** LLM недоступна или так и не вернула корректный ответ. */
public class LlmException extends RuntimeException {

    private final boolean timeout;
    private final transient Map<String, String> gateway;

    public LlmException(String message, boolean timeout, Map<String, String> gateway) {
        super(message);
        this.timeout = timeout;
        this.gateway = gateway == null ? Map.of() : Map.copyOf(gateway);
    }

    /** Превышено предельное время ответа (TOTAL_TIMEOUT). */
    public boolean isTimeout() {
        return timeout;
    }

    /** Заголовки шлюза (x-request-id и др.) последнего ответа — для разбора с командой шлюза. */
    public Map<String, String> gateway() {
        return gateway;
    }
}
