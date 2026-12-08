package ru.hse.photochecker.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import tools.jackson.databind.ObjectMapper;

import ru.hse.photochecker.config.LlmProperties;
import ru.hse.photochecker.dto.CheckItem;
import ru.hse.photochecker.dto.LlmResult;
import ru.hse.photochecker.dto.TestType;

/**
 * Клиент OpenAI-совместимого chat/completions (перенос из прототипа).
 * Фото — image_url с data:image/jpeg;base64; ответ по JSON Schema с откатом json_schema → json_object → none;
 * потоковый режим (SSE); повторы при ответе не по схеме, 429 и 5xx; общий предел времени.
 */
@Service
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    private static final List<String> TRACE_HEADERS =
            List.of("x-request-id", "x-bifrost-trace-id", "x-bifrost-resolved-model", "x-bifrost-routing-info-key");
    private static final Map<String, String> FORMAT_FALLBACK =
            Map.of("json_schema", "json_object", "json_object", "none");

    private final LlmProperties props;
    private final ObjectMapper mapper;
    private final HttpClient http;
    private final String systemPrompt;
    private final String userPrompt;
    private final Map<String, Object> extraParams;
    /** Текущий response_format: откатывается, если модель его не поддерживает, и запоминается. */
    private volatile String format;

    public LlmClient(LlmProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
        resetResponseFormat();
        this.systemPrompt = loadPrompt(props.systemPromptFile(), "prompt/system.txt");
        this.userPrompt = loadPrompt(null, "prompt/user.txt");
        this.extraParams = parseExtra(props.extraParams());
        HttpClient.Builder b = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10));
        if (!props.verifySsl()) {
            b.sslContext(trustAll());
        }
        this.http = b.build();
    }

    public String chatUrl() {
        return props.chatUrl();
    }

    /** Вернуть формат ответа из настроек (после откатов json_schema → json_object → none). */
    public void resetResponseFormat() {
        format = props.responseFormat() == null ? "json_schema" : props.responseFormat();
    }

    public String model() {
        return props.model();
    }

    /** Список моделей шлюза — проверка связи и ключа. */
    public List<String> listModels() {
        HttpRequest req = HttpRequest.newBuilder(URI.create(props.modelsUrl()))
                .timeout(Duration.ofSeconds(15))
                .headers(headers(false))
                .GET().build();
        try {
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() >= 400) {
                throw new LlmException("HTTP " + resp.statusCode() + " на " + props.modelsUrl() + ": " + cut(resp.body(), 200),
                        false, trace(resp));
            }
            Object data = mapper.readValue(resp.body(), Object.class);
            Object list = data instanceof Map<?, ?> m && m.containsKey("data") ? m.get("data") : data;
            List<String> ids = new ArrayList<>();
            if (list instanceof List<?> l) {
                for (Object o : l) {
                    if (o instanceof Map<?, ?> m && m.get("id") != null) {
                        ids.add(String.valueOf(m.get("id")));
                    }
                }
            }
            return ids;
        } catch (IOException e) {
            throw new LlmException("не удалось подключиться к " + props.modelsUrl() + ": " + e, false, Map.of());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("запрос прерван", false, Map.of());
        }
    }

    /** Проверка фото; deadline — предельный момент, после которого повторы прекращаются. */
    public LlmResult check(byte[] jpeg, Instant deadline) {
        String dataUrl = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg);
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));
        messages.add(Map.of("role", "user", "content", List.of(
                Map.of("type", "text", "text", userPrompt),
                Map.of("type", "image_url", "image_url", Map.of("url", dataUrl)))));

        int attempts = 0;
        String lastError = "нет ответа";
        boolean connectFailed = false;
        Map<String, String> trace = Map.of();
        long started = System.nanoTime();

        while (attempts <= props.maxRetries()) {
            attempts++;
            Duration remaining = Duration.between(Instant.now(), deadline);
            if (remaining.isNegative() || remaining.isZero()) {
                throw new LlmException("LLM не ответила за отведённое время: " + lastError, true, trace);
            }
            String fmt = format;
            Reply reply;
            try {
                reply = send(payload(messages, fmt), remaining);
            } catch (TimeoutException e) {
                lastError = "нет ответа за " + remaining.toSeconds() + " с";
                log.warn("попытка {}: {}", attempts, lastError);
                continue;
            } catch (ConnectException e) {
                connectFailed = true;
                lastError = "не удалось подключиться к " + props.chatUrl() + ": " + e.getMessage();
                log.warn("попытка {}: {}", attempts, lastError);
                pause(backoff(attempts), deadline);
                continue;
            } catch (IOException e) {
                lastError = "сетевая ошибка при запросе к " + props.chatUrl() + ": " + e.getClass().getSimpleName() + ": " + e.getMessage();
                log.warn("попытка {}: {}", attempts, lastError);
                pause(backoff(attempts), deadline);
                continue;
            }
            if (!reply.trace().isEmpty()) {
                trace = reply.trace();
            }

            // Модель или шлюз не поддерживает response_format — откатываемся, попытка не считается
            if ((reply.status() == 400 || reply.status() == 422) && FORMAT_FALLBACK.containsKey(fmt)) {
                String next = FORMAT_FALLBACK.get(fmt);
                log.warn("response_format={} отклонён (HTTP {}: {}), пробую {}", fmt, reply.status(), cut(reply.text(), 200), next);
                format = next;
                attempts--;
                continue;
            }
            if (reply.status() == 401 || reply.status() == 403) {
                throw new LlmException("доступ к LLM запрещён (HTTP " + reply.status() + "): проверьте LLM_API_KEY. "
                        + cut(reply.text(), 200), false, trace);
            }
            if (reply.status() == 404) {
                throw new LlmException("HTTP 404 на " + props.chatUrl() + ": проверьте LLM_BASE_URL, LLM_CHAT_PATH и LLM_MODEL. "
                        + cut(reply.text(), 200), false, trace);
            }
            if (reply.status() == 429 || reply.status() >= 500) {
                lastError = "HTTP " + reply.status() + ": " + cut(reply.text(), 300);
                Duration delay = reply.retryAfter() != null ? reply.retryAfter() : backoff(attempts);
                log.warn("попытка {}: {}, повтор через {} с {}", attempts, lastError, delay.toSeconds(), reply.trace());
                pause(delay, deadline);
                continue;
            }
            if (reply.status() >= 400) {
                throw new LlmException("HTTP " + reply.status() + ": " + cut(reply.text(), 500), false, trace);
            }

            String content = reply.text();
            try {
                if (content == null || content.isBlank()) {
                    throw new LlmResponseParser.InvalidResponseException("пустой ответ");
                }
                List<CheckItem> checks = LlmResponseParser.parse(content, mapper);
                long latency = (System.nanoTime() - started) / 1_000_000;
                return new LlmResult(checks, props.model(), attempts, fmt, props.stream(), latency, reply.trace());
            } catch (LlmResponseParser.InvalidResponseException e) {
                lastError = "ответ не по схеме: " + e.getMessage();
                log.warn("попытка {}: {} {}", attempts, lastError, reply.trace());
                if (content != null && !content.isBlank()) {
                    // даём модели её ответ и описание ошибки, просим исправить
                    List<Map<String, Object>> retry = new ArrayList<>(messages.subList(0, 2));
                    retry.add(Map.of("role", "assistant", "content", cut(content, 4000)));
                    retry.add(Map.of("role", "user", "content", "Ответ не соответствует требуемой схеме: " + e.getMessage()
                            + ". Верни исправленный JSON: объект {\"checks\": [...]} ровно с 9 элементами "
                            + "(test_type, result = successed|failed, comment). Только JSON."));
                    messages = retry;
                }
            }
        }
        if (connectFailed && lastError.startsWith("не удалось подключиться")) {
            lastError += " — адрес недоступен. Проверьте LLM_BASE_URL и доступ из контейнера во внутреннюю сеть "
                    + "(VPN, DNS, прокси; подсеть Docker не должна пересекаться с адресом шлюза).";
        }
        throw new LlmException("LLM не вернула корректный ответ за " + attempts + " попыт.: " + lastError, false, trace);
    }

    // ------------------------------------------------------------------ запрос

    /** Ответ одного запроса: статус, текст модели (или тело ошибки), заголовки шлюза, Retry-After. */
    private record Reply(int status, String text, Map<String, String> trace, Duration retryAfter) {
    }

    private Map<String, Object> payload(List<Map<String, Object>> messages, String fmt) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("model", props.model());
        p.put("stream", props.stream());
        p.put("temperature", props.temperature());
        p.put("max_tokens", props.maxTokens());
        if (props.seed() != null) {
            p.put("seed", props.seed());
        }
        p.put("messages", messages);
        if ("json_schema".equals(fmt)) {
            p.put("response_format", Map.of("type", "json_schema",
                    "json_schema", Map.of("name", "photo_check", "strict", true, "schema", responseSchema())));
        } else if ("json_object".equals(fmt)) {
            p.put("response_format", Map.of("type", "json_object"));
        }
        p.putAll(extraParams);
        return p;
    }

    static Map<String, Object> responseSchema() {
        List<String> codes = Arrays.stream(TestType.values()).map(TestType::code).toList();
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", "object");
        item.put("additionalProperties", false);
        item.put("required", List.of("test_type", "result", "comment"));
        item.put("properties", Map.of(
                "test_type", Map.of("type", "string", "enum", codes),
                "result", Map.of("type", "string", "enum", List.of(CheckItem.SUCCESS, CheckItem.FAILED)),
                "comment", Map.of("type", "string")));
        Map<String, Object> checks = new LinkedHashMap<>();
        checks.put("type", "array");
        checks.put("minItems", codes.size());
        checks.put("maxItems", codes.size());
        checks.put("items", item);
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("required", List.of("checks"));
        schema.put("properties", Map.of("checks", checks));
        return schema;
    }

    /**
     * Один запрос. Тело читается целиком (в потоковом режиме — до конца потока),
     * ожидание ограничено оставшимся временем.
     */
    private Reply send(Map<String, Object> payload, Duration remaining) throws IOException, TimeoutException {
        Duration timeout = remaining.compareTo(props.requestTimeout()) < 0 ? remaining : props.requestTimeout();
        HttpRequest req = HttpRequest.newBuilder(URI.create(props.chatUrl()))
                .timeout(timeout)
                .headers(headers(props.stream()))
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload), StandardCharsets.UTF_8))
                .build();
        CompletableFuture<HttpResponse<String>> future = http.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        HttpResponse<String> resp;
        try {
            resp = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw e;
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new IOException("запрос прерван", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof java.net.http.HttpTimeoutException) {
                throw new TimeoutException(cause.getMessage());
            }
            if (cause instanceof ConnectException ce) {
                throw ce;
            }
            if (cause instanceof IOException io) {
                throw io;
            }
            throw new IOException(cause);
        }
        Map<String, String> trace = trace(resp);
        Duration retryAfter = resp.headers().firstValue("retry-after").flatMap(LlmClient::seconds).orElse(null);
        String body = resp.body();
        if (resp.statusCode() >= 400) {
            return new Reply(resp.statusCode(), body, trace, retryAfter);
        }
        String contentType = resp.headers().firstValue("content-type").orElse("");
        if (contentType.contains("text/event-stream")) {
            SseContent sse = sseContent(body);
            if (sse.error() != null) {
                return new Reply(502, "ошибка в потоке ответа: " + sse.error(), trace, null);
            }
            return new Reply(resp.statusCode(), sse.text(), trace, null);
        }
        return new Reply(resp.statusCode(), jsonContent(body), trace, null);
    }

    record SseContent(String text, String error) {
    }

    /** Текст из событий SSE «data: {...}» (choices[].delta.content); событие error прерывает разбор. */
    SseContent sseContent(String body) {
        StringBuilder sb = new StringBuilder();
        for (String line : body.split("\\r?\\n")) {
            if (!line.startsWith("data:")) {
                continue;
            }
            String chunk = line.substring(5).strip();
            if (chunk.isEmpty() || chunk.equals("[DONE]")) {
                continue;
            }
            Object event;
            try {
                event = mapper.readValue(chunk, Object.class);
            } catch (RuntimeException e) {
                continue;
            }
            if (!(event instanceof Map<?, ?> ev)) {
                continue;
            }
            if (ev.get("error") != null) {
                return new SseContent(sb.toString(), cut(String.valueOf(ev.get("error")), 500));
            }
            if (ev.get("choices") instanceof List<?> choices) {
                for (Object c : choices) {
                    if (c instanceof Map<?, ?> choice) {
                        Object delta = choice.get("delta") != null ? choice.get("delta") : choice.get("message");
                        if (delta instanceof Map<?, ?> d && d.get("content") instanceof String s) {
                            sb.append(s);
                        }
                    }
                }
            }
        }
        return new SseContent(sb.toString(), null);
    }

    /** Текст ответа без потока: choices[0].message.content (строка или список частей). */
    private String jsonContent(String body) {
        try {
            Object data = mapper.readValue(body, Object.class);
            if (data instanceof Map<?, ?> m && m.get("choices") instanceof List<?> choices && !choices.isEmpty()
                    && choices.get(0) instanceof Map<?, ?> c0 && c0.get("message") instanceof Map<?, ?> msg) {
                Object content = msg.get("content");
                if (content instanceof List<?> parts) {
                    StringBuilder sb = new StringBuilder();
                    for (Object p : parts) {
                        if (p instanceof Map<?, ?> pm && pm.get("text") instanceof String s) {
                            sb.append(s);
                        }
                    }
                    return sb.toString();
                }
                return content == null ? "" : String.valueOf(content);
            }
        } catch (RuntimeException ignored) {
            // вернём пустую строку — сработает «ответ не по схеме»
        }
        return "";
    }

    private String[] headers(boolean stream) {
        List<String> h = new ArrayList<>(List.of("Content-Type", "application/json",
                "Accept", stream ? "text/event-stream" : "application/json"));
        if (props.apiKey() != null && !props.apiKey().isBlank()) {
            h.add("Authorization");
            h.add("Bearer " + props.apiKey());
        }
        return h.toArray(String[]::new);
    }

    private static Map<String, String> trace(HttpResponse<?> resp) {
        Map<String, String> t = new LinkedHashMap<>();
        for (String name : TRACE_HEADERS) {
            resp.headers().firstValue(name).ifPresent(v -> t.put(name, v));
        }
        return t;
    }

    /** Retry-After в секундах (дата HTTP не поддерживается — тогда обычная пауза); не больше 30 с. */
    private static java.util.Optional<Duration> seconds(String value) {
        try {
            double s = Double.parseDouble(value.strip());
            return s >= 0 ? java.util.Optional.of(Duration.ofMillis((long) (Math.min(s, 30) * 1000))) : java.util.Optional.empty();
        } catch (NumberFormatException e) {
            return java.util.Optional.empty();
        }
    }

    private static Duration backoff(int attempt) {
        return Duration.ofSeconds(Math.min(1L << attempt, 10));
    }

    private static void pause(Duration delay, Instant deadline) {
        Duration left = Duration.between(Instant.now(), deadline);
        Duration d = delay.compareTo(left) < 0 ? delay : left;
        if (d.isNegative() || d.isZero()) {
            return;
        }
        try {
            Thread.sleep(d.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------------ настройка

    private static String loadPrompt(String file, String classpath) {
        try {
            if (file != null && !file.isBlank()) {
                return Files.readString(Path.of(file), StandardCharsets.UTF_8).strip();
            }
            try (InputStream in = new ClassPathResource(classpath).getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось прочитать промпт " + (file != null && !file.isBlank() ? file : classpath), e);
        }
    }

    private Map<String, Object> parseExtra(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        Object parsed = mapper.readValue(json, Object.class);
        if (!(parsed instanceof Map<?, ?> m)) {
            throw new IllegalStateException("LLM_EXTRA_PARAMS должен быть JSON-объектом");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(String.valueOf(k), v));
        return out;
    }

    private static SSLContext trustAll() {
        try {
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }}, new SecureRandom());
            return ctx;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String cut(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
