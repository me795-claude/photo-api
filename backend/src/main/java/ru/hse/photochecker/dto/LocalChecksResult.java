package ru.hse.photochecker.dto;

import java.util.Map;

/**
 * Проверки кодом: только failed-пункты (успешные не влияют на итог) и метрики для разбора.
 */
public record LocalChecksResult(Map<TestType, CheckItem> failures, Map<String, Number> metrics) {

    public static LocalChecksResult disabled() {
        return new LocalChecksResult(Map.of(), Map.of());
    }
}
