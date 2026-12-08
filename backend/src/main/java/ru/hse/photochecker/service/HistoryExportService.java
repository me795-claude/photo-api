package ru.hse.photochecker.service;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.stream.Collectors;

import org.apache.ibatis.cursor.Cursor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ru.hse.photochecker.dto.CheckSource;
import ru.hse.photochecker.dto.CheckStatus;
import ru.hse.photochecker.dto.HistoryFilter;
import ru.hse.photochecker.dto.HistoryItemDto;
import ru.hse.photochecker.dto.TestType;
import ru.hse.photochecker.repository.read.HistoryReadRepository;

/** Выгрузка истории в XLSX по текущим фильтрам (ТЗ, 7.1): потоково, не более MAX_ROWS строк. */
@Service
public class HistoryExportService {

    public static final int MAX_ROWS = 100_000;
    private static final String[] HEADERS = {"Дата и время", "Система", "Идентификатор системы", "Статус", "Вердикт",
            "Не пройдено", "Непройденные требования", "Длительность, мс", "Файл", "Размер, байт", "Ошибка", "requestId"};
    private static final int[] WIDTHS = {20, 28, 20, 12, 14, 12, 50, 16, 28, 14, 50, 38};

    private final HistoryReadRepository history;
    private final AuditService audit;
    private final TransactionTemplate readOnly;

    public HistoryExportService(HistoryReadRepository history, AuditService audit, PlatformTransactionManager tx) {
        this.history = history;
        this.audit = audit;
        this.readOnly = new TransactionTemplate(tx);
        this.readOnly.setReadOnly(true);
    }

    /** Выгрузка фиксируется в журнале — в ней персональные данные (ТЗ, 11). */
    public int export(HistoryFilter filter, ZoneId zone, long actorId, OutputStream out) {
        // транзакция нужна, чтобы PostgreSQL отдавал строки курсором (fetchSize), а не всю выборку сразу
        Integer rows = readOnly.execute(status -> write(filter, zone, out));
        var details = HistoryService.describe(filter);
        details.put("rows", String.valueOf(rows));
        audit.log(actorId, "HISTORY_EXPORTED", "CHECK_REQUEST", null, details);
        return rows == null ? 0 : rows;
    }

    private int write(HistoryFilter filter, ZoneId zone, OutputStream out) {
        int rows = 0;
        try (SXSSFWorkbook wb = new SXSSFWorkbook(200);
             Cursor<HistoryItemDto> cursor = history.stream(filter, MAX_ROWS)) {
            Sheet sheet = wb.createSheet("История");
            CellStyle head = wb.createCellStyle();
            Font bold = wb.createFont();
            bold.setBold(true);
            head.setFont(bold);
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("dd.mm.yyyy hh:mm:ss"));

            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                Cell c = header.createCell(i);
                c.setCellValue(HEADERS[i]);
                c.setCellStyle(head);
                sheet.setColumnWidth(i, WIDTHS[i] * 256);
            }
            sheet.createFreezePane(0, 1);

            for (HistoryItemDto r : cursor) {
                Row row = sheet.createRow(++rows);
                Cell when = row.createCell(0);
                when.setCellValue(LocalDateTime.ofInstant(r.createdAt(), zone));
                when.setCellStyle(date);
                row.createCell(1).setCellValue(r.source() == CheckSource.WEB_TEST ? "Тестовая страница" : nz(r.systemName()));
                row.createCell(2).setCellValue(nz(r.systemCode()));
                row.createCell(3).setCellValue(r.status() == CheckStatus.SUCCESS ? "Выполнен" : "Ошибка");
                row.createCell(4).setCellValue(r.overall() == null ? "" : "successed".equals(r.overall()) ? "Прошло" : "Не прошло");
                if (r.status() == CheckStatus.SUCCESS) {
                    row.createCell(5).setCellValue(r.failedTypes().size());
                }
                row.createCell(6).setCellValue(r.failedTypes().stream()
                        .map(t -> TestType.byCode(t).map(TestType::title).orElse(t)).collect(Collectors.joining("; ")));
                if (r.durationMs() != null) {
                    row.createCell(7).setCellValue(r.durationMs());
                }
                row.createCell(8).setCellValue(nz(r.fileName()));
                if (r.fileSize() != null) {
                    row.createCell(9).setCellValue(r.fileSize());
                }
                row.createCell(10).setCellValue(nz(r.errorMessage()));
                row.createCell(11).setCellValue(r.id().toString());
            }
            sheet.setAutoFilter(new CellRangeAddress(0, Math.max(rows, 1), 0, HEADERS.length - 1));
            wb.write(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return rows;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
