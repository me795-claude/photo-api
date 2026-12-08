package ru.hse.photochecker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import ru.hse.photochecker.service.LlmClient;

/** Этап 2: проверка фото через API систем и тестовую страницу; заглушка LLM вместо шлюза. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(EmbeddedPostgresConfig.class)
class PhotoCheckIntegrationTest {

    static final MockLlmServer LLM;
    static final Path PHOTOS;

    static {
        try {
            LLM = new MockLlmServer(0);
            PHOTOS = Files.createTempDirectory("photos");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("llm.base-url", LLM::baseUrl);
        r.add("llm.api-key", () -> "test-key");
        r.add("llm.max-retries", () -> "2");
        r.add("check.photo-storage-dir", PHOTOS::toString);
        r.add("check.public-rate-limit-per-min", () -> "1000");
        r.add("check.total-timeout", () -> "8s");
    }

    @AfterAll
    static void stop() {
        LLM.close();
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    LlmClient llmClient;

    static final byte[] GOOD = TestImages.jpeg(TestImages.colorPortrait(700, 900));

    @BeforeEach
    void reset() {
        LLM.reset();
        llmClient.resetResponseFormat();
    }

    private void system(String code, String secret, boolean active, int ratePerMin) {
        jdbc.update("DELETE FROM check_request WHERE client_system_id IN (SELECT id FROM client_system WHERE code = ?)", code);
        jdbc.update("DELETE FROM client_system WHERE code = ?", code);
        jdbc.update("INSERT INTO client_system (code, name, secret_hash, secret_prefix, is_active, rate_limit_per_min) "
                + "VALUES (?, ?, ?, ?, ?, ?)", code, "Система " + code, encoder.encode(secret), secret.substring(0, 6), active, ratePerMin);
    }

    private static MockMultipartHttpServletRequestBuilder apiCheck(byte[] file) {
        return multipart("/api/v1/check").file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", file));
    }

    @Test
    void publicCheckReturnsNineItemsAndIsRecordedWithoutPhoto() throws Exception {
        LLM.fail = Set.of("glasses");
        MvcResult r = mvc.perform(multipart("/api/public/check").file(new MockMultipartFile("file", "me.jpg", "image/jpeg", GOOD)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overall").value("failed"))
                .andExpect(jsonPath("$.checks.length()").value(9))
                .andExpect(jsonPath("$.checks[0].test_type").value("format"))
                .andExpect(jsonPath("$.checks[0].result").value("successed"))
                .andExpect(jsonPath("$.checks[8].result").value("failed"))
                .andExpect(jsonPath("$.checks[8].comment").value("[mock] не пройдено: glasses"))
                .andExpect(jsonPath("$.meta.model").value(MockLlmServer.MODEL))
                .andExpect(jsonPath("$.meta.response_format").value("json_schema"))
                .andExpect(jsonPath("$.meta.gateway['x-request-id']").value("mock-req-1"))
                .andReturn();

        // запрос в LLM — потоком, с картинкой и параметрами из настроек
        String body = LLM.bodies.get(0);
        assertThat(body).contains("\"stream\":true", "\"enable_thinking\":false", "\"json_schema\"", "data:image/jpeg;base64,");

        UUID id = UUID.fromString(field(r, "requestId"));
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM check_request WHERE id = ?", id);
        assertThat(row).containsEntry("source", "WEB_TEST").containsEntry("status", "SUCCESS")
                .containsEntry("overall", "failed").containsEntry("llm_request_id", "mock-req-1");
        assertThat(row.get("photo_ref")).isNull();
        assertThat(row.get("client_system_id")).isNull();
        assertThat(String.valueOf(row.get("checks"))).contains("\"test_type\": \"glasses\"");
    }

    @Test
    void localChecksOverrideLlmVerdict() throws Exception {
        byte[] gray = TestImages.jpeg(TestImages.grayscale(TestImages.colorPortrait(700, 900)));
        mvc.perform(multipart("/api/public/check").file(new MockMultipartFile("file", "bw.jpg", "image/jpeg", gray)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overall").value("failed"))
                .andExpect(jsonPath("$.checks[2].test_type").value("lighting_color"))
                .andExpect(jsonPath("$.checks[2].result").value("failed"))
                .andExpect(jsonPath("$.checks[2].comment").value("Фото чёрно-белое — требуется цветная фотография."))
                .andExpect(jsonPath("$.meta.llm_checks[2].result").value("successed"));
    }

    @Test
    void apiRequiresValidClientCredentials() throws Exception {
        system("hr-portal", "s3cret-hr-portal-1", true, 60);
        system("old-system", "s3cret-old-system", false, 60);

        mvc.perform(apiCheck(GOOD)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CLIENT"));
        mvc.perform(apiCheck(GOOD).header("X-Client-Id", "hr-portal").header("X-Client-Secret", "wrong"))
                .andExpect(status().isUnauthorized());
        mvc.perform(apiCheck(GOOD).header("X-Client-Id", "old-system").header("X-Client-Secret", "s3cret-old-system"))
                .andExpect(status().isUnauthorized());
        assertThat(LLM.chatRequests.get()).isZero();
    }

    @Test
    void apiCheckStoresPhotoAndResultCanBeReadOnlyByOwner() throws Exception {
        system("hr-portal", "s3cret-hr-portal-1", true, 60);
        system("other", "s3cret-other-sys", true, 60);
        MvcResult r = mvc.perform(apiCheck(GOOD).header("X-Client-Id", "hr-portal").header("X-Client-Secret", "s3cret-hr-portal-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overall").value("successed"))
                .andExpect(jsonPath("$.meta").doesNotExist())
                .andReturn();
        String id = field(r, "requestId");

        String photoRef = jdbc.queryForObject("SELECT photo_ref FROM check_request WHERE id = ?::uuid", String.class, id);
        assertThat(photoRef).endsWith(id + ".jpg");
        assertThat(Files.readAllBytes(PHOTOS.resolve(photoRef))).isEqualTo(GOOD);

        mvc.perform(get("/api/v1/check/" + id).header("X-Client-Id", "hr-portal").header("X-Client-Secret", "s3cret-hr-portal-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId").value(id))
                .andExpect(jsonPath("$.checks.length()").value(9));
        mvc.perform(get("/api/v1/check/" + id).header("X-Client-Id", "other").header("X-Client-Secret", "s3cret-other-sys"))
                .andExpect(status().isNotFound());
    }

    @Test
    void fallsBackFromJsonSchemaAndRetriesBadAnswer() throws Exception {
        system("hr-portal", "s3cret-hr-portal-1", true, 60);
        LLM.rejectJsonSchema = true;
        LLM.mode = MockLlmServer.Mode.GARBAGE_THEN_OK;
        mvc.perform(apiCheck(GOOD).param("meta", "true").header("X-Client-Id", "hr-portal").header("X-Client-Secret", "s3cret-hr-portal-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.response_format").value("json_object"))
                .andExpect(jsonPath("$.meta.attempts").value(2));
        // повторный запрос содержит ответ модели и описание ошибки
        assertThat(LLM.bodies.get(LLM.bodies.size() - 1)).contains("Ответ не соответствует требуемой схеме");
    }

    @Test
    void llmFailureIsRecordedAsError() throws Exception {
        system("hr-portal", "s3cret-hr-portal-1", true, 60);
        LLM.mode = MockLlmServer.Mode.ALWAYS_500;
        MvcResult r = mvc.perform(apiCheck(GOOD).header("X-Client-Id", "hr-portal").header("X-Client-Secret", "s3cret-hr-portal-1"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("LLM_UNAVAILABLE"))
                .andExpect(jsonPath("$.requestId").exists())
                .andReturn();
        assertThat(LLM.chatRequests.get()).isEqualTo(3); // 1 + LLM_MAX_RETRIES
        String id = field(r, "requestId");
        Map<String, Object> row = jdbc.queryForMap("SELECT status, overall, error_message FROM check_request WHERE id = ?::uuid", id);
        assertThat(row.get("status")).isEqualTo("ERROR");
        assertThat(row.get("overall")).isNull();
        assertThat(String.valueOf(row.get("error_message"))).contains("HTTP 500");
    }

    @Test
    void invalidFileAndRateLimit() throws Exception {
        system("tiny", "s3cret-tiny-limit", true, 2);
        mvc.perform(apiCheck("не картинка".getBytes()).header("X-Client-Id", "tiny").header("X-Client-Secret", "s3cret-tiny-limit"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_AN_IMAGE"));
        mvc.perform(apiCheck(GOOD).header("X-Client-Id", "tiny").header("X-Client-Secret", "s3cret-tiny-limit"))
                .andExpect(status().isOk());
        mvc.perform(apiCheck(GOOD).header("X-Client-Id", "tiny").header("X-Client-Secret", "s3cret-tiny-limit"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMIT"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM check_request r JOIN client_system s ON s.id = r.client_system_id "
                + "WHERE s.code = 'tiny' AND r.status = 'ERROR'", Long.class)).isEqualTo(1L);
    }

    @Test
    void testTypesAreListed() throws Exception {
        mvc.perform(get("/api/public/test-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(9))
                .andExpect(jsonPath("$[8].test_type").value("glasses"))
                .andExpect(jsonPath("$[8].title").value("Очки"));
    }

    private static String field(MvcResult r, String name) throws Exception {
        Matcher m = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(r.getResponse().getContentAsString());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }
}
