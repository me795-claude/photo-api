package ru.hse.photochecker.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Результат по одному пункту: формат ответа из постановки (test_type, result, comment). */
public record CheckItem(
        @JsonProperty("test_type") String testType,
        String result,
        String comment) {

    public static final String SUCCESS = "successed";
    public static final String FAILED = "failed";

    public boolean failed() {
        return FAILED.equals(result);
    }

    public static CheckItem success(TestType t) {
        return new CheckItem(t.code(), SUCCESS, "");
    }

    public static CheckItem failed(TestType t, String comment) {
        return new CheckItem(t.code(), FAILED, comment);
    }
}
