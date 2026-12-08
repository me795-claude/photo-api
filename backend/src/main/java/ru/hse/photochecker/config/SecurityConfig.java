package ru.hse.photochecker.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

import ru.hse.photochecker.service.AuthService;

/**
 * Ролевая модель (ТЗ, раздел 5): веб-интерфейс — серверная сессия + CSRF,
 * открыты только вход, тестовая страница проверки и health.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, AuthService auth,
                                                   SecurityContextRepository contextRepository) throws Exception {
        http
                .securityContext(c -> c.securityContextRepository(contextRepository))
                .csrf(c -> c
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())
                        // API внешних систем аутентифицируется заголовками, без cookie
                        .ignoringRequestMatchers("/api/v1/**"))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/auth/login", "/api/auth/logout").permitAll()
                        .requestMatchers("/api/public/**").permitAll()
                        // внешние системы: аутентификация заголовками в CheckApiController
                        .requestMatchers("/api/v1/**").permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/api/admin/users/**", "/api/admin/systems/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) ->
                                JsonProblem.write(res, 401, "UNAUTHORIZED", "Требуется вход в систему."))
                        .accessDeniedHandler((req, res, ex) ->
                                JsonProblem.write(res, 403, "FORBIDDEN", "Недостаточно прав для этого действия.")))
                .addFilterBefore(new SessionUserFilter(auth, contextRepository), AuthorizationFilter.class)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable);
        return http.build();
    }
}
