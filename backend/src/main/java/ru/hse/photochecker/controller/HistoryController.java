package ru.hse.photochecker.controller;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.io.FileSystemResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ru.hse.photochecker.dto.CheckSource;
import ru.hse.photochecker.dto.CheckStatus;
import ru.hse.photochecker.dto.HistoryDetailDto;
import ru.hse.photochecker.dto.HistoryFilter;
import ru.hse.photochecker.dto.HistoryPageDto;
import ru.hse.photochecker.dto.HistoryStatsDto;
import ru.hse.photochecker.dto.SessionUser;
import ru.hse.photochecker.dto.SystemOptionDto;
import ru.hse.photochecker.service.ClientSystemService;
import ru.hse.photochecker.service.HistoryExportService;
import ru.hse.photochecker.service.HistoryService;
import ru.hse.photochecker.service.ServiceException;

/**
 * История запросов: ADMIN и VIEWER (ТЗ, 5.1). Фильтры одинаковы для списка, показателей и выгрузки;
 * период — моменты времени в ISO 8601 (интерфейс передаёт границы дней в часовом поясе пользователя).
 */
@RestController
@RequestMapping("/api/admin/history")
public class HistoryController {

    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final HistoryService history;
    private final HistoryExportService export;
    private final ClientSystemService systems;

    public HistoryController(HistoryService history, HistoryExportService export, ClientSystemService systems) {
        this.history = history;
        this.export = export;
        this.systems = systems;
    }

    @GetMapping
    public HistoryPageDto page(@RequestParam(required = false) Long systemId,
                               @RequestParam(required = false) CheckSource source,
                               @RequestParam(required = false) CheckStatus status,
                               @RequestParam(required = false) String overall,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "20") int size) {
        return history.page(filter(systemId, source, status, overall, from, to), page, size);
    }

    @GetMapping("/stats")
    public HistoryStatsDto stats(@RequestParam(required = false) Long systemId,
                                 @RequestParam(required = false) CheckSource source,
                                 @RequestParam(required = false) CheckStatus status,
                                 @RequestParam(required = false) String overall,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return history.stats(filter(systemId, source, status, overall, from, to));
    }

    @GetMapping("/export")
    public void export(@RequestParam(required = false) Long systemId,
                       @RequestParam(required = false) CheckSource source,
                       @RequestParam(required = false) CheckStatus status,
                       @RequestParam(required = false) String overall,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
                       @RequestParam(required = false) String tz,
                       @AuthenticationPrincipal SessionUser me,
                       HttpServletResponse response) throws IOException {
        HistoryFilter f = filter(systemId, source, status, overall, from, to);
        ZoneId zone = zone(tz);
        response.setContentType(XLSX.toString());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename("history-" + LocalDate.now(zone) + ".xlsx").build().toString());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        export.export(f, zone, me.id(), response.getOutputStream());
    }

    /** Системы для фильтра — доступны и наблюдателю, в отличие от раздела «Системы». */
    @GetMapping("/systems")
    public List<SystemOptionDto> systems() {
        return systems.options();
    }

    @GetMapping("/{id}")
    public HistoryDetailDto detail(@PathVariable UUID id) {
        return history.detail(id);
    }

    @GetMapping("/{id}/photo")
    public ResponseEntity<FileSystemResource> photo(@PathVariable UUID id, @AuthenticationPrincipal SessionUser me) {
        HistoryService.Photo p = history.photo(id, me.id());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(p.contentType()))
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(new FileSystemResource(p.file()));
    }

    private static HistoryFilter filter(Long systemId, CheckSource source, CheckStatus status, String overall,
                                        Instant from, Instant to) {
        if (overall != null && !overall.isBlank() && !overall.equals("successed") && !overall.equals("failed")) {
            throw ServiceException.badRequest("BAD_FILTER", "Вердикт — successed или failed.");
        }
        if (from != null && to != null && !from.isBefore(to)) {
            throw ServiceException.badRequest("BAD_PERIOD", "Начало периода должно быть раньше конца.");
        }
        return new HistoryFilter(systemId, source, status, overall == null || overall.isBlank() ? null : overall, from, to);
    }

    private static ZoneId zone(String tz) {
        if (tz != null && !tz.isBlank()) {
            try {
                return ZoneId.of(tz);
            } catch (DateTimeException ignored) {
                // неизвестный пояс — время сервера
            }
        }
        return ZoneId.systemDefault();
    }
}
