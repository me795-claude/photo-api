package ru.hse.photochecker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Этап 3: подключённые системы и секреты, история с фильтрами, карточка, фото, выгрузка XLSX.
 * База общая с другими тестами — свои данные помечены префиксом и удаляются после тестов.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(EmbeddedPostgresConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SystemsAndHistoryIntegrationTest {

    static final String PASSWORD = "Test-Pass-12345";
    static final Path PHOTOS;

    static {
        try {
            PHOTOS = Files.createTempDirectory("photos-history");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("check.photo-storage-dir", PHOTOS::toString);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder encoder;

    MockHttpSession admin;
    MockHttpSession viewer;

    @BeforeAll
    void users() throws Exception {
        cleanup();
        String hash = encoder.encode(PASSWORD);
        jdbc.update("INSERT INTO app_user (login, full_name, password_hash, role, must_change_password) VALUES "
                + "('t3-admin', 'Админ этапа 3', ?, 'ADMIN', FALSE), ('t3-viewer', 'Наблюдатель этапа 3', ?, 'VIEWER', FALSE)",
                hash, hash);
        admin = login("t3-admin");
        viewer = login("t3-viewer");
    }

    @AfterAll
    void cleanup() {
        jdbc.update("DELETE FROM audit_log WHERE user_id IN (SELECT id FROM app_user WHERE login LIKE 't3-%') "
                + "OR (action = 'API_AUTH_REJECTED' AND details ->> 'clientId' LIKE 't3-%')");
        jdbc.update("DELETE FROM check_request WHERE client_system_id IN (SELECT id FROM client_system WHERE code LIKE 't3-%')");
        jdbc.update("DELETE FROM client_system WHERE code LIKE 't3-%'");
        jdbc.update("DELETE FROM app_user WHERE login LIKE 't3-%'");
    }

    @Test
    void systemLifecycleWithSecretRotation() throws Exception {
        MvcResult created = mvc.perform(post("/api/admin/systems").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"t3-hr\",\"name\":\"Кадровый портал\",\"description\":\"Пропуска сотрудников\","
                                + "\"contact\":\"Иванов И. И.\",\"rateLimitPerMin\":30}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.system.code").value("t3-hr"))
                .andExpect(jsonPath("$.system.active").value(true))
                .andExpect(jsonPath("$.system.rateLimitPerMin").value(30))
                .andExpect(jsonPath("$.system.requests30d").value(0))
                .andReturn();
        String secret = field(created, "secret");
        long id = Long.parseLong(number(created, "id"));
        assertThat(secret).hasSize(43).matches("[A-Za-z0-9_-]+");
        assertThat(field(created, "secretPrefix")).isEqualTo(secret.substring(0, 6));
        assertThat(created.getResponse().getContentAsString()).doesNotContain("secretHash");

        // секрет действует: запрос проходит аутентификацию (несуществующая проверка → 404, не 401)
        apiGet("t3-hr", secret).andExpect(status().isNotFound());
        apiGet("t3-hr", "wrong-secret").andExpect(status().isUnauthorized());

        mvc.perform(post("/api/admin/systems").session(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"T3-HR\",\"name\":\"Дубль\",\"rateLimitPerMin\":60}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CODE_TAKEN"))
                .andExpect(jsonPath("$.fields.code").exists());
        mvc.perform(post("/api/admin/systems").session(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"плохой код\",\"name\":\"\",\"rateLimitPerMin\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.code").exists())
                .andExpect(jsonPath("$.fields.name").exists())
                .andExpect(jsonPath("$.fields.rateLimitPerMin").exists());

        // перевыпуск: старый секрет сразу перестаёт действовать (в том числе из кеша проверки)
        MvcResult rotated = mvc.perform(post("/api/admin/systems/" + id + "/rotate-secret").session(admin).with(csrf()))
                .andExpect(status().isOk()).andReturn();
        String secret2 = field(rotated, "secret");
        assertThat(secret2).isNotEqualTo(secret);
        apiGet("t3-hr", secret).andExpect(status().isUnauthorized());
        apiGet("t3-hr", secret2).andExpect(status().isNotFound());

        mvc.perform(put("/api/admin/systems/" + id).session(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Кадровый портал 2\",\"description\":\"\",\"contact\":\"\",\"rateLimitPerMin\":120}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Кадровый портал 2"))
                .andExpect(jsonPath("$.rateLimitPerMin").value(120));

        mvc.perform(post("/api/admin/systems/" + id + "/block").session(admin).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        apiGet("t3-hr", secret2).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/systems/" + id + "/unblock").session(admin).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        apiGet("t3-hr", secret2).andExpect(status().isNotFound());

        assertThat(jdbc.queryForList("SELECT action FROM audit_log WHERE object_type = 'CLIENT_SYSTEM' AND object_id = ? "
                + "AND user_id IS NOT NULL ORDER BY id", String.class, String.valueOf(id)))
                .containsExactly("SYSTEM_CREATED", "SECRET_ROTATED", "SYSTEM_UPDATED", "SYSTEM_BLOCKED", "SYSTEM_UNBLOCKED");
        // журнал отказов: неверный секрет, старый секрет, отключённая система
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'API_AUTH_REJECTED' "
                + "AND details ->> 'clientId' = 't3-hr'", Long.class)).isEqualTo(3L);
    }

    @Test
    void viewerCannotManageSystems() throws Exception {
        mvc.perform(get("/api/admin/systems").session(viewer)).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/systems").session(viewer).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"t3-x\",\"name\":\"X\",\"rateLimitPerMin\":60}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/history/systems").session(viewer)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/history")).andExpect(status().isUnauthorized());
    }

    @Test
    void historyFiltersStatsDetailPhotoAndExport() throws Exception {
        jdbc.update("INSERT INTO client_system (code, name) VALUES ('t3-hist', 'Система истории')");
        long sys = jdbc.queryForObject("SELECT id FROM client_system WHERE code = 't3-hist'", Long.class);
        Instant now = Instant.now();
        UUID ok1 = row(sys, now.minus(Duration.ofHours(1)), "SUCCESS", "successed", 1000, null, "2026/12/01/a.jpg");
        UUID ok2 = row(sys, now.minus(Duration.ofDays(2)), "SUCCESS", "successed", 3000, null, null);
        UUID bad = row(sys, now.minus(Duration.ofDays(3)), "SUCCESS", "failed", 2000, null, "2026/12/01/missing.jpg");
        UUID err = row(sys, now.minus(Duration.ofDays(40)), "ERROR", null, 110000, "LLM: HTTP 500", null);
        byte[] photo = TestImages.jpeg(TestImages.colorPortrait(70, 90));
        Files.createDirectories(PHOTOS.resolve("2026/12/01"));
        Files.write(PHOTOS.resolve("2026/12/01/a.jpg"), photo);

        String base = "/api/admin/history?systemId=" + sys;
        mvc.perform(get(base).session(viewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items[0].id").value(ok1.toString()))
                .andExpect(jsonPath("$.items[0].systemName").value("Система истории"))
                .andExpect(jsonPath("$.items[0].hasPhoto").value(true))
                .andExpect(jsonPath("$.items[3].id").value(err.toString()));
        mvc.perform(get(base + "&overall=failed").session(viewer))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(bad.toString()))
                .andExpect(jsonPath("$.items[0].failedTypes[0]").value("glasses"))
                .andExpect(jsonPath("$.items[0].failedTypes.length()").value(2));
        mvc.perform(get(base + "&status=ERROR").session(viewer))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].errorMessage").value("LLM: HTTP 500"));
        mvc.perform(get(base + "&from=" + now.minus(Duration.ofDays(7)) + "&to=" + now.minus(Duration.ofDays(1))).session(viewer))
                .andExpect(jsonPath("$.total").value(2));
        mvc.perform(get(base + "&size=20&page=1").session(viewer))
                .andExpect(jsonPath("$.total").value(4)).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get(base + "&size=7").session(viewer))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BAD_PAGE_SIZE"));
        mvc.perform(get(base + "&status=DONE").session(viewer))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BAD_PARAMETER"));

        mvc.perform(get("/api/admin/history/stats?systemId=" + sys).session(viewer))
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.successed").value(2))
                .andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.errors").value(1))
                .andExpect(jsonPath("$.avgDurationMs").value(2000));

        mvc.perform(get("/api/admin/history/" + bad).session(viewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemCode").value("t3-hist"))
                .andExpect(jsonPath("$.checks[0].test_type").value("glasses"))
                .andExpect(jsonPath("$.llmChecks[0].result").value("successed"))
                .andExpect(jsonPath("$.localChecks.metrics.blur").value(12.5))
                .andExpect(jsonPath("$.photoAvailable").value(false))
                .andExpect(jsonPath("$.photoExpired").value(true));
        mvc.perform(get("/api/admin/history/" + ok1).session(viewer))
                .andExpect(jsonPath("$.photoAvailable").value(true));

        mvc.perform(get("/api/admin/history/" + ok1 + "/photo").session(viewer))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(content().bytes(photo));
        mvc.perform(get("/api/admin/history/" + bad + "/photo").session(viewer))
                .andExpect(status().isGone()).andExpect(jsonPath("$.code").value("PHOTO_EXPIRED"));
        mvc.perform(get("/api/admin/history/" + ok2 + "/photo").session(viewer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/history/" + UUID.randomUUID()).session(viewer)).andExpect(status().isNotFound());

        // число запросов за 30 дней в списке систем — без ошибки 40-дневной давности
        mvc.perform(get("/api/admin/systems").session(admin))
                .andExpect(jsonPath("$[?(@.code == 't3-hist')].requests30d").value(3));

        MvcResult x = mvc.perform(get("/api/admin/history/export?systemId=" + sys + "&tz=Europe/Moscow").session(viewer))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("history-")))
                .andReturn();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(x.getResponse().getContentAsByteArray()))) {
            Sheet s = wb.getSheetAt(0);
            assertThat(s.getLastRowNum()).isEqualTo(4);
            assertThat(s.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Дата и время");
            assertThat(s.getRow(1).getCell(1).getStringCellValue()).isEqualTo("Система истории");
            assertThat(s.getRow(3).getCell(4).getStringCellValue()).isEqualTo("Не прошло");
            assertThat(s.getRow(3).getCell(6).getStringCellValue()).isEqualTo("Очки; Головной убор");
            assertThat(s.getRow(4).getCell(3).getStringCellValue()).isEqualTo("Ошибка");
            assertThat(s.getRow(4).getCell(11).getStringCellValue()).isEqualTo(err.toString());
        }
        assertThat(jdbc.queryForList("SELECT action FROM audit_log WHERE user_id = (SELECT id FROM app_user WHERE login = 't3-viewer')",
                String.class)).contains("PHOTO_VIEWED", "HISTORY_EXPORTED");
    }

    private UUID row(long sys, Instant at, String status, String overall, int ms, String error, String photoRef) {
        UUID id = UUID.randomUUID();
        String checks = overall == null ? null : "failed".equals(overall)
                ? "[{\"test_type\":\"glasses\",\"result\":\"failed\",\"comment\":\"Блики\"},"
                + "{\"test_type\":\"format\",\"result\":\"successed\",\"comment\":\"\"},"
                + "{\"test_type\":\"headwear\",\"result\":\"failed\",\"comment\":\"Кепка\"}]"
                : "[{\"test_type\":\"format\",\"result\":\"successed\",\"comment\":\"\"}]";
        String llm = checks == null ? null : "[{\"test_type\":\"glasses\",\"result\":\"successed\",\"comment\":\"\"}]";
        String local = checks == null ? null : "{\"failures\":[],\"metrics\":{\"blur\":12.5}}";
        jdbc.update("INSERT INTO check_request (id, client_system_id, source, created_at, finished_at, duration_ms, status, "
                        + "overall, checks, llm_checks, local_checks, error_message, photo_ref, file_name, file_size, content_type) "
                        + "VALUES (?, ?, 'API', ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), CAST(? AS jsonb), ?, ?, 'p.jpg', 1000, 'image/jpeg')",
                id, sys, Timestamp.from(at), Timestamp.from(at.plusMillis(ms)), ms, status, overall, checks, llm, local, error, photoRef);
        return id;
    }

    private org.springframework.test.web.servlet.ResultActions apiGet(String clientId, String secret) throws Exception {
        return mvc.perform(get("/api/v1/check/" + UUID.randomUUID()).header("X-Client-Id", clientId).header("X-Client-Secret", secret));
    }

    private MockHttpSession login(String login) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"" + login + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) r.getRequest().getSession(false);
    }

    private static String field(MvcResult r, String name) throws Exception {
        Matcher m = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(r.getResponse().getContentAsString());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    private static String number(MvcResult r, String name) throws Exception {
        Matcher m = Pattern.compile("\"" + name + "\":(\\d+)").matcher(r.getResponse().getContentAsString());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }
}
