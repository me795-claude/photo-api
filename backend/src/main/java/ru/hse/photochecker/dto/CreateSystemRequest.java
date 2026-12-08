package ru.hse.photochecker.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateSystemRequest(
        @NotBlank
        @Pattern(regexp = "[A-Za-z0-9._-]{2,64}", message = "от 2 до 64 символов: латинские буквы, цифры, точка, дефис, подчёркивание")
        String code,
        @NotBlank @Size(max = 200) String name,
        @Size(max = 2000) String description,
        @Size(max = 200) String contact,
        @Min(value = 1, message = "не меньше 1") @Max(value = 10000, message = "не больше 10 000") int rateLimitPerMin) {
}
