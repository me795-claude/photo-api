package ru.hse.photochecker.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ru.hse.photochecker.config.SessionUserFilter;
import ru.hse.photochecker.dto.ChangePasswordRequest;
import ru.hse.photochecker.dto.CurrentUserDto;
import ru.hse.photochecker.dto.LoginRequest;
import ru.hse.photochecker.dto.SessionUser;
import ru.hse.photochecker.service.AuthService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;
    private final SecurityContextRepository contextRepository;

    public AuthController(AuthService auth, SecurityContextRepository contextRepository) {
        this.auth = auth;
        this.contextRepository = contextRepository;
    }

    @PostMapping("/login")
    public CurrentUserDto login(@Valid @RequestBody LoginRequest req, HttpServletRequest request,
                                HttpServletResponse response) {
        SessionUser user = auth.login(req.login(), req.password());
        if (request.getSession(false) != null) {
            request.changeSessionId(); // защита от фиксации сессии
        }
        storeInSession(user, request, response);
        return CurrentUserDto.of(user);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public CurrentUserDto me(@AuthenticationPrincipal SessionUser user) {
        return CurrentUserDto.of(user);
    }

    @PostMapping("/change-password")
    public CurrentUserDto changePassword(@AuthenticationPrincipal SessionUser user,
                                         @Valid @RequestBody ChangePasswordRequest req,
                                         HttpServletRequest request, HttpServletResponse response) {
        SessionUser updated = auth.changePassword(user.id(), req.currentPassword(), req.newPassword());
        request.changeSessionId();
        storeInSession(updated, request, response);
        return CurrentUserDto.of(updated);
    }

    private void storeInSession(SessionUser user, HttpServletRequest request, HttpServletResponse response) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(SessionUserFilter.authentication(user));
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
    }
}
