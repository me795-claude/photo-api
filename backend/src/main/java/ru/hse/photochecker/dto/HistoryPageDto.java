package ru.hse.photochecker.dto;

import java.util.List;

public record HistoryPageDto(List<HistoryItemDto> items, long total, int page, int size) {
}
