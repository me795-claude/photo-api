package ru.hse.photochecker.dto;

import java.time.Instant;

/**
 * Фильтры истории (ТЗ, 7.1, Q-1): система или тестовая страница, статус, вердикт, период [from, to).
 * null — без ограничения.
 */
public record HistoryFilter(Long systemId, CheckSource source, CheckStatus status, String overall,
                            Instant from, Instant to) {
}
