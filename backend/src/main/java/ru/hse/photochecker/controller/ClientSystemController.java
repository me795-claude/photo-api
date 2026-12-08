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

import ru.hse.photochecker.dto.ClientSystemDto;
import ru.hse.photochecker.dto.ClientSystemWithSecretDto;
import ru.hse.photochecker.dto.CreateSystemRequest;
import ru.hse.photochecker.dto.SessionUser;
import ru.hse.photochecker.dto.UpdateSystemRequest;
import ru.hse.photochecker.service.ClientSystemService;

/** Подключённые системы; доступ только у роли ADMIN (SecurityConfig). */
@RestController
@RequestMapping("/api/admin/systems")
public class ClientSystemController {

    private final ClientSystemService systems;

    public ClientSystemController(ClientSystemService systems) {
        this.systems = systems;
    }

    @GetMapping
    public List<ClientSystemDto> list() {
        return systems.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClientSystemWithSecretDto create(@Valid @RequestBody CreateSystemRequest req,
                                            @AuthenticationPrincipal SessionUser me) {
        return systems.create(req, me.id());
    }

    @PutMapping("/{id}")
    public ClientSystemDto update(@PathVariable long id, @Valid @RequestBody UpdateSystemRequest req,
                                  @AuthenticationPrincipal SessionUser me) {
        return systems.update(id, req, me.id());
    }

    @PostMapping("/{id}/block")
    public ClientSystemDto block(@PathVariable long id, @AuthenticationPrincipal SessionUser me) {
        return systems.setActive(id, false, me.id());
    }

    @PostMapping("/{id}/unblock")
    public ClientSystemDto unblock(@PathVariable long id, @AuthenticationPrincipal SessionUser me) {
        return systems.setActive(id, true, me.id());
    }

    @PostMapping("/{id}/rotate-secret")
    public ClientSystemWithSecretDto rotateSecret(@PathVariable long id, @AuthenticationPrincipal SessionUser me) {
        return systems.rotateSecret(id, me.id());
    }
}
