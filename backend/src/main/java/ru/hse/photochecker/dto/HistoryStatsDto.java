package ru.hse.photochecker.dto;

/** Полоса показателей над историей (ТЗ, 7.1): за выбранный период и фильтры. */
public record HistoryStatsDto(long total, long successed, long failed, long errors, Long avgDurationMs) {
}
