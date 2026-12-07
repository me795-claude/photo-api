package ru.hse.photochecker.service;

import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import ru.hse.photochecker.repository.write.AuditWriteRepository;

/** Журнал действий пользователей веб-интерфейса (ТЗ, 5.4). */
@Service
public class AuditService {

    private final AuditWriteRepository repository;

    public AuditService(AuditWriteRepository repository) {
        this.repository = repository;
    }

    public void log(Long userId, String action, String objectType, Object objectId, Map<String, String> details) {
        repository.insert(userId, action, objectType, objectId == null ? null : objectId.toString(), toJson(details));
    }

    /** Плоский JSON из строк: без зависимости от версии Jackson. */
    static String toJson(Map<String, String> details) {
        if (details == null || details.isEmpty()) {
            return null;
        }
        return details.entrySet().stream()
                .map(e -> quote(e.getKey()) + ":" + quote(e.getValue()))
                .collect(Collectors.joining(",", "{", "}"));
    }

    private static String quote(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}
