package ru.hse.photochecker.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Настройки приложения из application.yml / .env (префикс app). */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Admin admin, Security security) {

    /** Первичный администратор: создаётся при первом запуске, если в базе нет пользователей. */
    public record Admin(String login, String initialPassword) {
    }

    /** Политика входа и паролей. */
    public record Security(int maxFailedAttempts, Duration lockDuration, int passwordMinLength) {
    }
}
