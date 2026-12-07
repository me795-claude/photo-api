package ru.hse.photochecker.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateUserRequest(@NotBlank @Size(max = 200) String fullName, @NotNull Role role) {
}
