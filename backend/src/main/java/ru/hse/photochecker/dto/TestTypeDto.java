package ru.hse.photochecker.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record TestTypeDto(@JsonProperty("test_type") String testType, String title, String description) {

    public static TestTypeDto of(TestType t) {
        return new TestTypeDto(t.code(), t.title(), t.description());
    }
}
