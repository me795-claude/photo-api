package ru.hse.photochecker.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
        @NotBlank
        @Pattern(regexp = "[A-Za-z0-9._-]{3,64}", message = "от 3 до 64 символов: латинские буквы, цифры, точка, дефис, подчёркивание")
        String login,
        @NotBlank @Size(max = 200) String fullName,
        @NotNull Role role) {
}
