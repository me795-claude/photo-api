package ru.hse.photochecker.config;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

import ru.hse.photochecker.dto.SessionUser;
import ru.hse.photochecker.service.AuthService;

/**
 * На каждом запросе к API сверяет пользователя сессии с базой:
 * заблокированный пользователь сразу теряет доступ, изменение роли применяется без повторного входа,
 * а пока не сменён временный пароль, доступны только /api/auth/**.
 */
public class SessionUserFilter extends OncePerRequestFilter {

    private final AuthService auth;
    private final SecurityContextRepository contextRepository;

    public SessionUserFilter(AuthService auth, SecurityContextRepository contextRepository) {
        this.auth = auth;
        this.contextRepository = contextRepository;
    }

    public static Authentication authentication(SessionUser user) {
        return UsernamePasswordAuthenticationToken.authenticated(user, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (current != null && current.getPrincipal() instanceof SessionUser user) {
            SessionUser fresh = auth.refresh(user.id());
            if (fresh == null) {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                JsonProblem.write(response, 401, "SESSION_ENDED",
                        "Учётная запись заблокирована. Обратитесь к администратору сервиса.");
                return;
            }
            if (!fresh.equals(user)) {
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication(fresh));
                SecurityContextHolder.setContext(context);
                contextRepository.saveContext(context, request, response);
            }
            if (fresh.mustChangePassword() && !request.getRequestURI().startsWith("/api/auth/")) {
                JsonProblem.write(response, 403, "PASSWORD_CHANGE_REQUIRED",
                        "Смените временный пароль, чтобы продолжить работу.");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
