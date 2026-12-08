package ru.hse.photochecker;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Заглушка LLM-шлюза (OpenAI-совместимый chat/completions) только на JDK — для тестов и ручной проверки.
 * Отвечает потоком SSE, как шлюз llm-api.hse.ru; ответ намеренно «грязный»: с &lt;think&gt; и markdown.
 *
 * <p>Запуск отдельно: {@code java backend/src/test/java/ru/hse/photochecker/MockLlmServer.java 3000}
 * (переменная MOCK_FAIL=glasses,face_eyes — какие пункты вернуть failed),
 * затем в backend: LLM_BASE_URL=http://localhost:3000.
 */
public class MockLlmServer implements AutoCloseable {

    public enum Mode {
        /** Корректный ответ. */
        OK,
        /** Первый ответ — не JSON, второй — корректный (проверка повторного запроса). */
        GARBAGE_THEN_OK,
        /** Всегда HTTP 500. */
        ALWAYS_500,
        /** Отвечает дольше, чем любой разумный таймаут. */
        SLOW
    }

    public static final String MODEL = "qwen3.8-flash-next";
    private static final String[] TYPES = {"format", "quality", "lighting_color", "background", "headwear",
            "head_position", "gaze_expression", "face_eyes", "glasses"};

    private final HttpServer server;
    public volatile Mode mode = Mode.OK;
    public volatile Set<String> fail = Set.of();
    public volatile boolean rejectJsonSchema;
    public final AtomicInteger chatRequests = new AtomicInteger();
    private final AtomicInteger answers = new AtomicInteger();
    public final List<String> bodies = new CopyOnWriteArrayList<>();

    public MockLlmServer(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/v1/models", ex -> respond(ex, 200, "application/json",
                "{\"data\":[{\"id\":\"" + MODEL + "\"},{\"id\":\"pplx-embed-v1-4b\"}]}"));
        server.createContext("/v1/chat/completions", this::chat);
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void reset() {
        mode = Mode.OK;
        fail = Set.of();
        rejectJsonSchema = false;
        chatRequests.set(0);
        answers.set(0);
        bodies.clear();
    }

    private void chat(HttpExchange ex) throws IOException {
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        int n = chatRequests.incrementAndGet();
        bodies.add(body);
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        if (auth == null || !auth.startsWith("Bearer ")) {
            respond(ex, 401, "application/json", "{\"error\":\"no api key\"}");
            return;
        }
        if (!body.contains("\"model\":\"" + MODEL + "\"")) {
            respond(ex, 404, "application/json", "{\"error\":\"model not found\"}");
            return;
        }
        if (!body.contains("data:image/jpeg;base64,")) {
            respond(ex, 400, "application/json", "{\"error\":\"image_url not found\"}");
            return;
        }
        if (rejectJsonSchema && body.contains("\"json_schema\"")) {
            respond(ex, 400, "application/json", "{\"error\":\"response_format json_schema is not supported\"}");
            return;
        }
        switch (mode) {
            case ALWAYS_500 -> {
                respond(ex, 500, "application/json", "{\"error\":\"upstream failure\"}");
                return;
            }
            case SLOW -> {
                try {
                    Thread.sleep(30_000);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                respond(ex, 500, "application/json", "{\"error\":\"too late\"}");
                return;
            }
            default -> {
            }
        }
        String content = mode == Mode.GARBAGE_THEN_OK && answers.incrementAndGet() == 1 ? "Извините, не могу оценить фото." : answer();
        if (body.contains("\"stream\":true")) {
            ex.getResponseHeaders().add("Content-Type", "text/event-stream");
            ex.getResponseHeaders().add("x-request-id", "mock-req-" + n);
            ex.getResponseHeaders().add("x-bifrost-resolved-model", MODEL);
            ex.sendResponseHeaders(200, 0);
            try (OutputStream out = ex.getResponseBody()) {
                for (int i = 0; i < content.length(); i += 40) {
                    String part = content.substring(i, Math.min(content.length(), i + 40));
                    out.write(("data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":" + quote(part) + "}}]}\n\n")
                            .getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
                out.write("data: {\"choices\":[],\"usage\":{\"prompt_tokens\":1}}\n\ndata: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
            }
        } else {
            respond(ex, 200, "application/json",
                    "{\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":" + quote(content) + "}}]}");
        }
    }

    private String answer() {
        StringBuilder sb = new StringBuilder("<think>оцениваю фото</think>\n```json\n{\"checks\":[");
        for (int i = 0; i < TYPES.length; i++) {
            boolean failed = fail.contains(TYPES[i]);
            sb.append(i == 0 ? "" : ",").append("{\"test_type\":\"").append(TYPES[i])
                    .append("\",\"result\":\"").append(failed ? "failed" : "successed")
                    .append("\",\"comment\":\"").append(failed ? "[mock] не пройдено: " + TYPES[i] : "").append("\"}");
        }
        return sb.append("]}\n```").toString();
    }

    private static void respond(HttpExchange ex, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", type);
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                default -> sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    public static void main(String[] args) throws IOException {
        MockLlmServer s = new MockLlmServer(args.length > 0 ? Integer.parseInt(args[0]) : 3000);
        String f = System.getenv("MOCK_FAIL");
        if (f != null && !f.isBlank()) {
            s.fail = Set.of(f.split(","));
        }
        System.out.println("Заглушка LLM: " + s.baseUrl() + " (failed: " + s.fail + ")");
    }
}
