package ru.hse.photochecker.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import ru.hse.photochecker.dto.CheckItem;
import ru.hse.photochecker.dto.TestType;

/**
 * Разбор ответа модели (перенос из прототипа): вырезает рассуждения &lt;think&gt; и markdown,
 * находит JSON, принимает {"checks":[...]}, массив или объект по test_type, нормализует синонимы результата
 * и требует ровно 9 пунктов без повторов.
 */
public final class LlmResponseParser {

    private static final Pattern THINK = Pattern.compile("(?is)<think>.*?</think>");
    private static final Pattern THINK_END = Pattern.compile("(?i)</think>");
    private static final Pattern FENCE = Pattern.compile("(?i)^\\s*```(?:json)?\\s*|\\s*```\\s*$");

    private static final Map<String, String> RESULT_ALIASES = Map.ofEntries(
            Map.entry("successed", CheckItem.SUCCESS), Map.entry("succeeded", CheckItem.SUCCESS),
            Map.entry("success", CheckItem.SUCCESS), Map.entry("successful", CheckItem.SUCCESS),
            Map.entry("passed", CheckItem.SUCCESS), Map.entry("pass", CheckItem.SUCCESS),
            Map.entry("ok", CheckItem.SUCCESS), Map.entry("true", CheckItem.SUCCESS), Map.entry("yes", CheckItem.SUCCESS),
            Map.entry("failed", CheckItem.FAILED), Map.entry("fail", CheckItem.FAILED),
            Map.entry("failure", CheckItem.FAILED), Map.entry("false", CheckItem.FAILED), Map.entry("no", CheckItem.FAILED));

    /** Ответ модели не соответствует схеме; текст уходит модели при повторном запросе. */
    public static class InvalidResponseException extends Exception {
        public InvalidResponseException(String message) {
            super(message);
        }
    }

    private LlmResponseParser() {
    }

    public static List<CheckItem> parse(String text, ObjectMapper mapper) throws InvalidResponseException {
        Object data = extractJson(text, mapper);
        List<?> items;
        if (data instanceof Map<?, ?> map && map.get("checks") instanceof List<?> list) {
            items = list;
        } else if (data instanceof List<?> list) {
            items = list;
        } else if (data instanceof Map<?, ?> map && map.keySet().stream().anyMatch(k -> TestType.byCode(String.valueOf(k)).isPresent())) {
            List<Object> converted = new ArrayList<>(); // {"format": {...}, ...} или {"format": "failed"}
            map.forEach((k, v) -> {
                Map<String, Object> item = new LinkedHashMap<>();
                if (v instanceof Map<?, ?> vm) {
                    vm.forEach((kk, vv) -> item.put(String.valueOf(kk), vv));
                } else {
                    item.put("result", v);
                }
                item.put("test_type", k);
                converted.add(item);
            });
            items = converted;
        } else {
            throw new InvalidResponseException("ожидался объект {\"checks\": [...]}");
        }

        Map<TestType, CheckItem> found = new EnumMap<>(TestType.class);
        List<String> problems = new ArrayList<>();
        for (Object o : items) {
            if (!(o instanceof Map<?, ?> item)) {
                problems.add("элемент не объект: " + o);
                continue;
            }
            String code = str(item.get("test_type")).toLowerCase(Locale.ROOT);
            TestType type = TestType.byCode(code).orElse(null);
            if (type == null) {
                problems.add("неизвестный test_type «" + code + "»");
                continue;
            }
            if (found.containsKey(type)) {
                problems.add("test_type «" + code + "» повторяется");
                continue;
            }
            String raw = str(item.get("result")).toLowerCase(Locale.ROOT);
            String result = RESULT_ALIASES.get(raw);
            if (result == null) {
                problems.add(code + ": недопустимое значение result «" + raw + "»");
                continue;
            }
            String comment = str(item.get("comment"));
            if (CheckItem.FAILED.equals(result)) {
                found.put(type, CheckItem.failed(type, comment.isEmpty() ? "Не пройдена проверка «" + type.title() + "»." : comment));
            } else {
                found.put(type, CheckItem.success(type));
            }
        }
        List<String> missing = new ArrayList<>();
        for (TestType t : TestType.values()) {
            if (!found.containsKey(t)) {
                missing.add(t.code());
            }
        }
        if (!missing.isEmpty()) {
            problems.add("нет проверок: " + String.join(", ", missing));
        }
        if (!problems.isEmpty()) {
            throw new InvalidResponseException(String.join("; ", problems));
        }
        return List.copyOf(found.values()); // EnumMap — в порядке TestType
    }

    static String stripReasoning(String text) {
        String t = THINK.matcher(text).replaceAll("");
        String[] parts = THINK_END.split(t, -1); // незакрытое начало рассуждений
        t = parts[parts.length - 1];
        return FENCE.matcher(t.strip()).replaceAll("").strip();
    }

    private static Object extractJson(String text, ObjectMapper mapper) throws InvalidResponseException {
        String t = stripReasoning(text == null ? "" : text);
        try {
            return mapper.readValue(t, Object.class);
        } catch (JacksonException ignored) {
            // ищем JSON внутри текста
        }
        int start = minNonNegative(t.indexOf('{'), t.indexOf('['));
        if (start < 0) {
            throw new InvalidResponseException("в ответе нет JSON");
        }
        int end = Math.max(t.lastIndexOf('}'), t.lastIndexOf(']'));
        if (end <= start) {
            throw new InvalidResponseException("некорректный JSON");
        }
        try {
            return mapper.readValue(t.substring(start, end + 1), Object.class);
        } catch (JacksonException e) {
            throw new InvalidResponseException("некорректный JSON: " + e.getOriginalMessage());
        }
    }

    private static int minNonNegative(int a, int b) {
        if (a < 0) {
            return b;
        }
        return b < 0 ? a : Math.min(a, b);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).strip();
    }
}
