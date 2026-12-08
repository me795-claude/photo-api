package ru.hse.photochecker.service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import tools.jackson.databind.ObjectMapper;

import ru.hse.photochecker.config.CheckProperties;
import ru.hse.photochecker.dto.CheckItem;
import ru.hse.photochecker.dto.CheckMeta;
import ru.hse.photochecker.dto.CheckRequestRecord;
import ru.hse.photochecker.dto.CheckResponse;
import ru.hse.photochecker.dto.CheckSource;
import ru.hse.photochecker.dto.CheckStatus;
import ru.hse.photochecker.dto.ClientSystem;
import ru.hse.photochecker.dto.JsonText;
import ru.hse.photochecker.dto.LlmResult;
import ru.hse.photochecker.dto.LocalChecksResult;
import ru.hse.photochecker.dto.PreparedImage;
import ru.hse.photochecker.dto.TestType;
import ru.hse.photochecker.repository.read.CheckRequestReadRepository;
import ru.hse.photochecker.repository.write.CheckRequestWriteRepository;

/**
 * Конвейер проверки (ТЗ, 3.2): подготовка фото → проверки кодом → LLM → слияние → запись в историю.
 * Каждый запрос, прошедший аутентификацию, попадает в историю — и успешный, и со сбоем.
 */
@Service
public class PhotoCheckService {

    private static final Logger log = LoggerFactory.getLogger(PhotoCheckService.class);

    /** Входные данные одного запроса. */
    public record CheckInput(byte[] data, String fileName, String contentType, CheckSource source,
                             ClientSystem system, String clientIp) {
    }

    private final ImagePreparationService images;
    private final LocalChecksService localChecks;
    private final LlmClient llm;
    private final PhotoStorageService storage;
    private final CheckRequestWriteRepository historyWrite;
    private final CheckRequestReadRepository historyRead;
    private final CheckProperties props;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final Semaphore slots;

    public PhotoCheckService(ImagePreparationService images, LocalChecksService localChecks, LlmClient llm,
                             PhotoStorageService storage, CheckRequestWriteRepository historyWrite,
                             CheckRequestReadRepository historyRead, CheckProperties props, ObjectMapper mapper,
                             Clock clock) {
        this.images = images;
        this.localChecks = localChecks;
        this.llm = llm;
        this.storage = storage;
        this.historyWrite = historyWrite;
        this.historyRead = historyRead;
        this.props = props;
        this.mapper = mapper;
        this.clock = clock;
        this.slots = new Semaphore(Math.max(1, props.maxConcurrent()), true);
    }

    public CheckResponse check(CheckInput in) {
        UUID id = UUID.randomUUID();
        Instant started = clock.instant();
        Draft draft = new Draft(id, in, started, sha256(in.data()));
        try {
            PreparedImage img = images.prepare(in.data());
            LocalChecksResult local = localChecks.analyze(img.original());
            LlmResult result = callLlm(img.jpegForLlm(), started);
            List<CheckItem> checks = merge(result.checks(), local);
            String overall = checks.stream().anyMatch(CheckItem::failed) ? CheckItem.FAILED : CheckItem.SUCCESS;
            String photoRef = in.source() == CheckSource.API ? storage.store(id, in.data(), img.format(), started) : null;

            long duration = Duration.between(started, clock.instant()).toMillis();
            List<CheckItem> localItems = List.copyOf(local.failures().values());
            CheckMeta meta = new CheckMeta(result.model(), duration, result.latencyMs(), result.attempts(),
                    result.responseFormat(), result.checks(), localItems, local.metrics(), result.gateway());
            Map<String, Object> localJson = new LinkedHashMap<>();
            localJson.put("failures", localItems);
            localJson.put("metrics", local.metrics());
            save(draft.success(overall, json(checks), json(result.checks()), json(localJson), photoRef,
                    result.model(), result.requestId()));
            log.info("Проверка {} ({}{}): {} за {} мс, попыток LLM {}", id, in.source(),
                    in.system() == null ? "" : ", " + in.system().code(), overall, duration, result.attempts());
            return new CheckResponse(id, overall, checks, meta);
        } catch (ServiceException e) {
            save(draft.error(e.getMessage(), null));
            throw e.with("requestId", id);
        } catch (LlmException e) {
            save(draft.error(e.getMessage(), e.gateway().get("x-request-id")));
            log.warn("Проверка {}: LLM — {} {}", id, e.getMessage(), e.gateway());
            String detail = e.isTimeout()
                    ? "Проверка не уложилась в отведённое время: LLM не ответила. Повторите попытку позже."
                    : "Сервис проверки временно недоступен: не удалось получить ответ LLM. Повторите попытку позже.";
            if (in.source() == CheckSource.API) {
                detail += " Причина: " + e.getMessage();
            }
            throw new ServiceException(e.isTimeout() ? HttpStatus.GATEWAY_TIMEOUT : HttpStatus.BAD_GATEWAY,
                    e.isTimeout() ? "LLM_TIMEOUT" : "LLM_UNAVAILABLE", detail).with("requestId", id);
        } catch (RuntimeException e) {
            save(draft.error("внутренняя ошибка: " + e, null));
            throw e;
        }
    }

    /** Ранее выполненная проверка этой системы; чужие запросы — как несуществующие. */
    public CheckResponse find(UUID id, ClientSystem system) {
        CheckRequestRecord r = historyRead.findByIdAndSystem(id, system.id())
                .orElseThrow(() -> ServiceException.notFound("Проверка с таким requestId не найдена."));
        if (r.status() == CheckStatus.ERROR) {
            throw ServiceException.conflict("CHECK_ERROR", "Проверка завершилась ошибкой: " + r.errorMessage())
                    .with("requestId", id);
        }
        CheckItem[] checks = mapper.readValue(r.checks().value(), CheckItem[].class);
        return new CheckResponse(id, r.overall(), List.of(checks), null);
    }

    /** Проверка кодом может только перевести пункт в failed (комментарии объединяются). */
    static List<CheckItem> merge(List<CheckItem> llmChecks, LocalChecksResult local) {
        List<CheckItem> out = new ArrayList<>(llmChecks.size());
        for (CheckItem item : llmChecks) {
            CheckItem lr = TestType.byCode(item.testType()).map(local.failures()::get).orElse(null);
            if (lr == null) {
                out.add(item);
                continue;
            }
            String comment = lr.comment();
            if (item.failed() && !item.comment().isBlank()) {
                comment = comment + " " + item.comment();
            }
            out.add(new CheckItem(item.testType(), CheckItem.FAILED, comment.strip()));
        }
        return out;
    }

    private LlmResult callLlm(byte[] jpeg, Instant started) {
        boolean acquired;
        try {
            acquired = slots.tryAcquire(props.queueTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            acquired = false;
        }
        if (!acquired) {
            throw new ServiceException(HttpStatus.SERVICE_UNAVAILABLE, "BUSY",
                    "Сервис перегружен проверками. Повторите попытку через минуту.").with("retryAfter", 60);
        }
        try {
            return llm.check(jpeg, started.plus(props.totalTimeout()));
        } finally {
            slots.release();
        }
    }

    private void save(CheckRequestRecord r) {
        try {
            historyWrite.insert(r);
        } catch (RuntimeException e) {
            log.error("Запрос {} не записан в историю", r.id(), e);
        }
    }

    private JsonText json(Object value) {
        return new JsonText(mapper.writeValueAsString(value));
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Общие поля записи истории. */
    private final class Draft {
        private final UUID id;
        private final CheckInput in;
        private final Instant started;
        private final String sha;

        Draft(UUID id, CheckInput in, Instant started, String sha) {
            this.id = id;
            this.in = in;
            this.started = started;
            this.sha = sha;
        }

        CheckRequestRecord success(String overall, JsonText checks, JsonText llmChecks, JsonText localChecks,
                                   String photoRef, String model, String llmRequestId) {
            return build(CheckStatus.SUCCESS, overall, checks, llmChecks, localChecks, null, photoRef, model, llmRequestId);
        }

        CheckRequestRecord error(String message, String llmRequestId) {
            return build(CheckStatus.ERROR, null, null, null, null, cut(message), null, llm.model(), llmRequestId);
        }

        private CheckRequestRecord build(CheckStatus status, String overall, JsonText checks, JsonText llmChecks,
                                         JsonText localChecks, String error, String photoRef, String model,
                                         String llmRequestId) {
            Instant finished = clock.instant();
            return new CheckRequestRecord(id, in.system() == null ? null : in.system().id(), in.source(), started, finished,
                    (int) Duration.between(started, finished).toMillis(), status, overall, checks, llmChecks, localChecks,
                    error, photoRef, sha, cut(in.fileName(), 255), (long) in.data().length, cut(in.contentType(), 100),
                    model, llmRequestId, in.clientIp());
        }
    }

    private static String cut(String s) {
        return cut(s, 2000);
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
