package ru.hse.photochecker.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import tools.jackson.databind.ObjectMapper;

import ru.hse.photochecker.dto.CheckItem;
import ru.hse.photochecker.dto.CheckRequestRecord;
import ru.hse.photochecker.dto.HistoryDetailDto;
import ru.hse.photochecker.dto.HistoryFilter;
import ru.hse.photochecker.dto.HistoryPageDto;
import ru.hse.photochecker.dto.HistoryStatsDto;
import ru.hse.photochecker.dto.JsonText;
import ru.hse.photochecker.dto.SystemOptionDto;
import ru.hse.photochecker.repository.read.CheckRequestReadRepository;
import ru.hse.photochecker.repository.read.ClientSystemReadRepository;
import ru.hse.photochecker.repository.read.HistoryReadRepository;

/** История запросов (ТЗ, 7.1): постраничный список, показатели, карточка, фото. */
@Service
public class HistoryService {

    public static final Set<Integer> PAGE_SIZES = Set.of(20, 50, 100);

    /** Файл фото и его тип для ответа. */
    public record Photo(Path file, String contentType) {
    }

    private final HistoryReadRepository history;
    private final CheckRequestReadRepository requests;
    private final ClientSystemReadRepository systems;
    private final PhotoStorageService storage;
    private final AuditService audit;
    private final ObjectMapper mapper;

    public HistoryService(HistoryReadRepository history, CheckRequestReadRepository requests,
                          ClientSystemReadRepository systems, PhotoStorageService storage, AuditService audit,
                          ObjectMapper mapper) {
        this.history = history;
        this.requests = requests;
        this.systems = systems;
        this.storage = storage;
        this.audit = audit;
        this.mapper = mapper;
    }

    public HistoryPageDto page(HistoryFilter filter, int page, int size) {
        if (!PAGE_SIZES.contains(size)) {
            throw ServiceException.badRequest("BAD_PAGE_SIZE", "Размер страницы — 20, 50 или 100 записей.");
        }
        if (page < 0) {
            throw ServiceException.badRequest("BAD_PAGE", "Номер страницы не может быть отрицательным.");
        }
        long total = history.count(filter);
        return new HistoryPageDto(history.find(filter, size, (long) page * size), total, page, size);
    }

    public HistoryStatsDto stats(HistoryFilter filter) {
        return history.stats(filter);
    }

    public HistoryDetailDto detail(UUID id) {
        CheckRequestRecord r = get(id);
        Optional<SystemOptionDto> system = r.clientSystemId() == null ? Optional.empty() : systems.findOption(r.clientSystemId());
        boolean available = storage.resolve(r.photoRef()).isPresent();
        return new HistoryDetailDto(r.id(), r.createdAt(), r.finishedAt(), r.durationMs(), r.clientSystemId(),
                system.map(SystemOptionDto::code).orElse(null), system.map(SystemOptionDto::name).orElse(null),
                r.source(), r.status(), r.overall(),
                r.checks() == null ? List.of() : List.of(mapper.readValue(r.checks().value(), CheckItem[].class)),
                raw(r.llmChecks()), raw(r.localChecks()), r.errorMessage(),
                available, r.photoRef() != null && !available, r.photoSha256(), r.fileName(), r.fileSize(),
                r.contentType(), r.llmModel(), r.llmRequestId(), r.clientIp());
    }

    /** Фото запроса; просмотр фиксируется в журнале — это персональные данные (ТЗ, 11). */
    public Photo photo(UUID id, long actorId) {
        CheckRequestRecord r = get(id);
        Path file = storage.resolve(r.photoRef()).orElseThrow(() -> r.photoRef() == null
                ? ServiceException.notFound("Фото этого запроса не сохранялось.")
                : new ServiceException(org.springframework.http.HttpStatus.GONE, "PHOTO_EXPIRED",
                        "Фото удалено: истёк срок хранения."));
        audit.log(actorId, "PHOTO_VIEWED", "CHECK_REQUEST", id, null);
        return new Photo(file, contentType(file));
    }

    private CheckRequestRecord get(UUID id) {
        return requests.findById(id).orElseThrow(() -> ServiceException.notFound("Запрос не найден."));
    }

    private Object raw(JsonText json) {
        return json == null ? null : mapper.readValue(json.value(), Object.class);
    }

    private static String contentType(Path file) {
        String name = file.getFileName().toString();
        if (name.endsWith(".png")) {
            return "image/png";
        }
        return name.endsWith(".webp") ? "image/webp" : "image/jpeg";
    }

    static Map<String, String> describe(HistoryFilter f) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        if (f.systemId() != null) m.put("systemId", f.systemId().toString());
        if (f.source() != null) m.put("source", f.source().name());
        if (f.status() != null) m.put("status", f.status().name());
        if (f.overall() != null) m.put("overall", f.overall());
        if (f.from() != null) m.put("from", f.from().toString());
        if (f.to() != null) m.put("to", f.to().toString());
        return m;
    }
}
