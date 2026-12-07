package ru.hse.photochecker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Сценарии этапа 1: первичный администратор, вход, смена пароля, роли, управление пользователями. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(EmbeddedPostgresConfig.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthAndUsersIntegrationTest {

    static final String ADMIN_NEW_PASSWORD = "Admin-Strong-42";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @Order(1)
    void bootstrapAdminMustChangePassword() throws Exception {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app_user", Long.class)).isEqualTo(1L);

        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());

        MockHttpSession session = login("admin", "Initial-Pass-1");
        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.mustChangePassword").value(true));

        // до смены временного пароля остальное API закрыто
        mvc.perform(get("/api/admin/users").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));

        // слабый пароль отклоняется
        mvc.perform(post("/api/auth/change-password").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Initial-Pass-1\",\"newPassword\":\"short1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));

        mvc.perform(post("/api/auth/change-password").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Initial-Pass-1\",\"newPassword\":\"" + ADMIN_NEW_PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false));

        mvc.perform(get("/api/admin/users").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].login").value("admin"))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
    }

    @Test
    @Order(2)
    void csrfIsRequiredForSessionRequests() throws Exception {
        MockHttpSession session = login("admin", ADMIN_NEW_PASSWORD);
        mvc.perform(post("/api/admin/users").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"nocsrf\",\"fullName\":\"Без токена\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(3)
    void adminCreatesViewerWithTemporaryPassword() throws Exception {
        MockHttpSession admin = login("admin", ADMIN_NEW_PASSWORD);
        MvcResult created = mvc.perform(post("/api/admin/users").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"viewer1\",\"fullName\":\"Иванова Мария\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.mustChangePassword").value(true))
                .andReturn();
        String temp = field(created, "temporaryPassword");
        assertThat(temp).hasSize(12);

        mvc.perform(post("/api/admin/users").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"VIEWER1\",\"fullName\":\"Дубль\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOGIN_TAKEN"));

        mvc.perform(post("/api/admin/users").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"x\",\"fullName\":\"\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.login").exists())
                .andExpect(jsonPath("$.fields.fullName").exists());

        // наблюдатель меняет пароль и не получает доступа к управлению пользователями
        MockHttpSession viewer = login("viewer1", temp);
        mvc.perform(post("/api/auth/change-password").session(viewer).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + temp + "\",\"newPassword\":\"Viewer-Pass-77\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/users").session(viewer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @Order(4)
    void blockedUserLosesSessionImmediately() throws Exception {
        MockHttpSession admin = login("admin", ADMIN_NEW_PASSWORD);
        MockHttpSession viewer = login("viewer1", "Viewer-Pass-77");
        long viewerId = jdbc.queryForObject("SELECT id FROM app_user WHERE login = 'viewer1'", Long.class);

        mvc.perform(post("/api/admin/users/" + viewerId + "/block").session(admin).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/auth/me").session(viewer))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_ENDED"));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"viewer1\",\"password\":\"Viewer-Pass-77\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("USER_BLOCKED"));

        // сброс пароля разблокированному пользователю снова требует смены пароля
        mvc.perform(post("/api/admin/users/" + viewerId + "/unblock").session(admin).with(csrf()))
                .andExpect(status().isOk());
        MvcResult reset = mvc.perform(post("/api/admin/users/" + viewerId + "/reset-password").session(admin).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.mustChangePassword").value(true))
                .andReturn();
        login("viewer1", field(reset, "temporaryPassword"));
    }

    @Test
    @Order(5)
    void lastAdminIsProtected() throws Exception {
        MockHttpSession admin = login("admin", ADMIN_NEW_PASSWORD);
        long adminId = jdbc.queryForObject("SELECT id FROM app_user WHERE login = 'admin'", Long.class);
        mvc.perform(post("/api/admin/users/" + adminId + "/block").session(admin).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SELF_BLOCK"));
        mvc.perform(put("/api/admin/users/" + adminId).session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Администратор\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SELF_DEMOTE"));
    }

    @Test
    @Order(6)
    void loginIsLockedAfterFiveFailures() throws Exception {
        MockHttpSession admin = login("admin", ADMIN_NEW_PASSWORD);
        mvc.perform(post("/api/admin/users").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"victim\",\"fullName\":\"Петров Пётр\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isCreated());
        for (int i = 1; i <= 4; i++) {
            badLogin("victim").andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
        }
        badLogin("victim").andExpect(jsonPath("$.code").value("LOGIN_LOCKED"));
        badLogin("victim").andExpect(jsonPath("$.code").value("LOGIN_LOCKED"));
        assertThat(jdbc.queryForObject(
                "SELECT locked_until > now() FROM app_user WHERE login = 'victim'", Boolean.class)).isTrue();
        // неизвестный логин — тот же ответ, что и неверный пароль
        badLogin("nobody").andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
    }

    @Test
    @Order(7)
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions badLogin(String login) throws Exception {
        return mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"" + login + "\",\"password\":\"wrong-password-1\"}"))
                .andExpect(status().isUnauthorized());
    }

    private MockHttpSession login(String login, String password) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"" + login + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) r.getRequest().getSession(false);
    }

    private static String field(MvcResult r, String name) throws Exception {
        Matcher m = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(r.getResponse().getContentAsString());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }
}
