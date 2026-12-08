package ru.hse.photochecker.service;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Ограничение частоты запросов: фиксированное окно в одну минуту на ключ (система или IP).
 * Хранится в памяти процесса — достаточно для одного экземпляра backend.
 */
@Service
public class RateLimiter {

    private record Window(long minute, int count) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public RateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Засчитывает запрос; при превышении — 429 с retryAfter (секунды до следующей минуты). */
    public void acquire(String key, int limitPerMinute, String message) {
        long nowMs = clock.millis();
        long minute = nowMs / 60_000;
        Window w = windows.compute(key, (k, old) ->
                old == null || old.minute() != minute ? new Window(minute, 1) : new Window(minute, old.count() + 1));
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(e -> e.getValue().minute() < minute);
        }
        if (w.count() > limitPerMinute) {
            long retryAfter = Math.max(1, ((minute + 1) * 60_000 - nowMs + 999) / 1000);
            throw new ServiceException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMIT", message).with("retryAfter", retryAfter);
        }
    }
}
