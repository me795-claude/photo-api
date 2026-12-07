package ru.hse.photochecker.service;

import java.security.SecureRandom;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import ru.hse.photochecker.config.AppProperties;

/** Хеширование, проверка политики и генерация временных паролей (ТЗ, 5.2). */
@Service
public class PasswordService {

    /** Без похожих символов (0/O, 1/l/I), чтобы временный пароль было легко переписать. */
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    private static final int TEMP_LENGTH = 12;

    private final PasswordEncoder encoder;
    private final AppProperties props;
    private final SecureRandom random = new SecureRandom();
    /** Хеш случайной строки: проверка пароля несуществующего пользователя занимает столько же времени. */
    private final String dummyHash;

    public PasswordService(PasswordEncoder encoder, AppProperties props) {
        this.encoder = encoder;
        this.props = props;
        this.dummyHash = encoder.encode(generateTemporary());
    }

    /** Холостая проверка пароля, чтобы по времени ответа нельзя было узнать, существует ли логин. */
    public void spendTime(String raw) {
        encoder.matches(raw == null ? "" : raw, dummyHash);
    }

    public String hash(String raw) {
        return encoder.encode(raw);
    }

    public boolean matches(String raw, String hash) {
        return raw != null && hash != null && encoder.matches(raw, hash);
    }

    public String generateTemporary() {
        StringBuilder sb = new StringBuilder(TEMP_LENGTH);
        for (int i = 0; i < TEMP_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    /** Проверка нового пароля; при нарушении — ServiceException с понятным текстом. */
    public void validateNew(String newPassword, String login, String currentHash) {
        int min = props.security().passwordMinLength();
        if (newPassword == null || newPassword.length() < min) {
            throw ServiceException.badRequest("WEAK_PASSWORD", "Пароль должен быть не короче " + min + " символов.");
        }
        if (newPassword.equalsIgnoreCase(login)) {
            throw ServiceException.badRequest("WEAK_PASSWORD", "Пароль не должен совпадать с логином.");
        }
        if (!newPassword.chars().anyMatch(Character::isLetter) || !newPassword.chars().anyMatch(Character::isDigit)) {
            throw ServiceException.badRequest("WEAK_PASSWORD", "Пароль должен содержать буквы и цифры.");
        }
        if (matches(newPassword, currentHash)) {
            throw ServiceException.badRequest("WEAK_PASSWORD", "Новый пароль должен отличаться от текущего.");
        }
    }
}
