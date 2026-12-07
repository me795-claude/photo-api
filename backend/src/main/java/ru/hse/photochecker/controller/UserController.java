package ru.hse.photochecker.controller;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ru.hse.photochecker.dto.CreateUserRequest;
import ru.hse.photochecker.dto.SessionUser;
import ru.hse.photochecker.dto.UpdateUserRequest;
import ru.hse.photochecker.dto.UserDto;
import ru.hse.photochecker.dto.UserWithPasswordDto;
import ru.hse.photochecker.service.UserService;

/** Пользователи веб-интерфейса; доступ только у роли ADMIN (SecurityConfig). */
@RestController
@RequestMapping("/api/admin/users")
public class UserController {

    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    @GetMapping
    public List<UserDto> list() {
        return users.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserWithPasswordDto create(@Valid @RequestBody CreateUserRequest req, @AuthenticationPrincipal SessionUser me) {
        return users.create(req, me.id());
    }

    @PutMapping("/{id}")
    public UserDto update(@PathVariable long id, @Valid @RequestBody UpdateUserRequest req,
                          @AuthenticationPrincipal SessionUser me) {
        return users.update(id, req, me.id());
    }

    @PostMapping("/{id}/block")
    public UserDto block(@PathVariable long id, @AuthenticationPrincipal SessionUser me) {
        return users.setActive(id, false, me.id());
    }

    @PostMapping("/{id}/unblock")
    public UserDto unblock(@PathVariable long id, @AuthenticationPrincipal SessionUser me) {
        return users.setActive(id, true, me.id());
    }

    @PostMapping("/{id}/reset-password")
    public UserWithPasswordDto resetPassword(@PathVariable long id, @AuthenticationPrincipal SessionUser me) {
        return users.resetPassword(id, me.id());
    }
}
