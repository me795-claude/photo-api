package ru.hse.photochecker.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Настройки проверки фото (префикс check): подготовка изображения, проверки кодом, лимиты, хранение. */
@ConfigurationProperties(prefix = "check")
public record CheckProperties(
        /** До какой длинной стороны уменьшать фото перед отправкой в LLM. */
        int imageMaxSide,
        /** Качество JPEG для LLM, 0..1. */
        float jpegQuality,
        /** Защита от «бомб»: максимум пикселей исходного изображения. */
        long maxPixels,
        /** Проверки кодом включены. */
        boolean localChecks,
        double aspectTolerance,
        double blurThreshold,
        double overexposedFrac,
        double underexposedFrac,
        /** Сколько проверок одновременно идёт в LLM; остальные ждут в очереди. */
        int maxConcurrent,
        /** Сколько запрос может ждать места в очереди, затем 503. */
        Duration queueTimeout,
        /** Предельное время ответа LLM с учётом повторов, затем 504. */
        Duration totalTimeout,
        /** Лимит запросов с открытой тестовой страницы на один IP в минуту. */
        int publicRateLimitPerMin,
        /** Каталог для фото из запросов внешних систем; пусто — не хранить. */
        String photoStorageDir) {
}
