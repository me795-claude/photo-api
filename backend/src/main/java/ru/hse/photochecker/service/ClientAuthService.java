package ru.hse.photochecker.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import ru.hse.photochecker.dto.ClientSystem;
import ru.hse.photochecker.repository.read.ClientSystemReadRepository;

/**
 * Аутентификация внешних систем (ТЗ, 4.1): заголовки X-Client-Id и X-Client-Secret,
 * в базе — только bcrypt-хеш секрета. Успешная проверка кешируется на 5 минут,
 * чтобы не считать bcrypt на каждый запрос; кеш сбрасывается при смене секрета.
 */
@Service
public class ClientAuthService {

    private static final Logger log = LoggerFactory.getLogger(ClientAuthService.class);
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    static final String INVALID = "Неверный идентификатор системы или секрет, либо доступ системы отключён.";

    private record Verified(String secretHash, String secretDigest, Instant until) {
    }

    private final ClientSystemReadRepository systems;
    private final PasswordService passwords;
    private final Clock clock;
    private final AuditService audit;
    private final Map<Long, Verified> cache = new ConcurrentHashMap<>();

    public ClientAuthService(ClientSystemReadRepository systems, PasswordService passwords, Clock clock,
                             AuditService audit) {
        this.systems = systems;
        this.passwords = passwords;
        this.clock = clock;
        this.audit = audit;
    }

    public ClientSystem authenticate(String clientId, String secret, String clientIp) {
        if (clientId == null || clientId.isBlank() || secret == null || secret.isBlank()) {
            throw new ServiceException(HttpStatus.UNAUTHORIZED, "INVALID_CLIENT",
                    "Передайте заголовки X-Client-Id и X-Client-Secret.");
        }
        ClientSystem system = systems.findByCode(clientId.strip()).orElse(null);
        if (system == null || !system.active() || system.secretHash() == null) {
            reject(clientId, system, clientIp,
                    system == null ? "система не найдена" : !system.active() ? "система отключена" : "секрет не выпущен");
        }
        String digest = sha256(secret);
        Instant now = clock.instant();
        Verified v = cache.get(system.id());
        if (v != null && v.until().isAfter(now) && v.secretHash().equals(system.secretHash()) && v.secretDigest().equals(digest)) {
            return system;
        }
        if (!passwords.matches(secret, system.secretHash())) {
            cache.remove(system.id());
            reject(clientId, system, clientIp, "неверный секрет");
        }
        cache.put(system.id(), new Verified(system.secretHash(), digest, now.plus(CACHE_TTL)));
        return system;
    }

    /** Отказ — в журнал (ТЗ, 4.1: «журнал отказов», без фото) и в лог; клиенту причина не раскрывается. */
    private void reject(String clientId, ClientSystem system, String ip, String reason) {
        log.warn("Отказ в доступе к API: X-Client-Id={}, IP={}, причина: {}", clientId, ip, reason);
        Map<String, String> details = new java.util.LinkedHashMap<>();
        details.put("clientId", clientId.length() > 64 ? clientId.substring(0, 64) : clientId);
        details.put("ip", ip);
        details.put("reason", reason);
        try {
            audit.log(null, "API_AUTH_REJECTED", "CLIENT_SYSTEM", system == null ? null : system.id(), details);
        } catch (RuntimeException e) {
            log.error("Отказ не записан в журнал", e);
        }
        throw new ServiceException(HttpStatus.UNAUTHORIZED, "INVALID_CLIENT", INVALID);
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
