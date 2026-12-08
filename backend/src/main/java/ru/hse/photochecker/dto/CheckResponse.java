package ru.hse.photochecker.dto;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Ответ проверки (ТЗ, 3.3): requestId, overall, checks; meta — по запросу. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CheckResponse(UUID requestId, String overall, List<CheckItem> checks, CheckMeta meta) {

    public CheckResponse withoutMeta() {
        return new CheckResponse(requestId, overall, checks, null);
    }
}
