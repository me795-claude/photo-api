package ru.hse.photochecker.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ru.hse.photochecker.dto.ClientSystemDto;
import ru.hse.photochecker.dto.ClientSystemWithSecretDto;
import ru.hse.photochecker.dto.CreateSystemRequest;
import ru.hse.photochecker.dto.SystemOptionDto;
import ru.hse.photochecker.dto.UpdateSystemRequest;
import ru.hse.photochecker.repository.read.ClientSystemReadRepository;
import ru.hse.photochecker.repository.write.ClientSystemWriteRepository;

/**
 * Подключённые системы (ТЗ, 4.1, 7.1): секрет — 32 случайных байта в base64url, показывается один раз,
 * в базе — bcrypt-хеш и первые 6 символов для опознания. Удаления нет — только отключение,
 * чтобы сохранить связь с историей запросов.
 */
@Service
public class ClientSystemService {

    static final int PREFIX_LENGTH = 6;
    private static final Duration STATS_PERIOD = Duration.ofDays(30);

    private final ClientSystemReadRepository systems;
    private final ClientSystemWriteRepository systemsWrite;
    private final PasswordService passwords;
    private final AuditService audit;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public ClientSystemService(ClientSystemReadRepository systems, ClientSystemWriteRepository systemsWrite,
                               PasswordService passwords, AuditService audit, Clock clock) {
        this.systems = systems;
        this.systemsWrite = systemsWrite;
        this.passwords = passwords;
        this.audit = audit;
        this.clock = clock;
    }

    public List<ClientSystemDto> list() {
        return systems.findAll(since());
    }

    public List<SystemOptionDto> options() {
        return systems.options();
    }

    @Transactional
    public ClientSystemWithSecretDto create(CreateSystemRequest req, long actorId) {
        String code = req.code().strip();
        if (systems.findByCode(code).isPresent()) {
            throw ServiceException.conflict("CODE_TAKEN", "Система с идентификатором «" + code + "» уже есть.")
                    .with("fields", Map.of("code", "Идентификатор уже занят."));
        }
        String secret = generateSecret();
        long id = systemsWrite.insert(code, req.name().strip(), text(req.description()), text(req.contact()),
                req.rateLimitPerMin(), passwords.hash(secret), secret.substring(0, PREFIX_LENGTH), clock.instant());
        Map<String, String> details = new LinkedHashMap<>();
        details.put("code", code);
        details.put("name", req.name().strip());
        audit.log(actorId, "SYSTEM_CREATED", "CLIENT_SYSTEM", id, details);
        return new ClientSystemWithSecretDto(get(id), secret);
    }

    @Transactional
    public ClientSystemDto update(long id, UpdateSystemRequest req, long actorId) {
        ClientSystemDto before = get(id);
        systemsWrite.update(id, req.name().strip(), text(req.description()), text(req.contact()), req.rateLimitPerMin());
        Map<String, String> details = new LinkedHashMap<>();
        details.put("name", req.name().strip());
        details.put("rateLimitPerMin", String.valueOf(req.rateLimitPerMin()));
        if (before.rateLimitPerMin() != req.rateLimitPerMin()) {
            details.put("rateLimitPerMinBefore", String.valueOf(before.rateLimitPerMin()));
        }
        audit.log(actorId, "SYSTEM_UPDATED", "CLIENT_SYSTEM", id, details);
        return get(id);
    }

    @Transactional
    public ClientSystemDto setActive(long id, boolean active, long actorId) {
        get(id);
        systemsWrite.setActive(id, active);
        audit.log(actorId, active ? "SYSTEM_UNBLOCKED" : "SYSTEM_BLOCKED", "CLIENT_SYSTEM", id, null);
        return get(id);
    }

    /** Новый секрет; прежний перестаёт действовать сразу (кеш проверки сравнивает хеш). */
    @Transactional
    public ClientSystemWithSecretDto rotateSecret(long id, long actorId) {
        get(id);
        String secret = generateSecret();
        systemsWrite.setSecret(id, passwords.hash(secret), secret.substring(0, PREFIX_LENGTH), clock.instant());
        audit.log(actorId, "SECRET_ROTATED", "CLIENT_SYSTEM", id, Map.of("prefix", secret.substring(0, PREFIX_LENGTH)));
        return new ClientSystemWithSecretDto(get(id), secret);
    }

    private ClientSystemDto get(long id) {
        return systems.findById(id, since()).orElseThrow(() -> ServiceException.notFound("Система не найдена."));
    }

    private Instant since() {
        return clock.instant().minus(STATS_PERIOD);
    }

    String generateSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String text(String s) {
        return s == null ? "" : s.strip();
    }
}
