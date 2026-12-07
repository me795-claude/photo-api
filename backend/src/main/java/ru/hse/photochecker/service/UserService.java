package ru.hse.photochecker.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ru.hse.photochecker.dto.AppUser;
import ru.hse.photochecker.dto.CreateUserRequest;
import ru.hse.photochecker.dto.Role;
import ru.hse.photochecker.dto.UpdateUserRequest;
import ru.hse.photochecker.dto.UserDto;
import ru.hse.photochecker.dto.UserWithPasswordDto;
import ru.hse.photochecker.repository.read.UserReadRepository;
import ru.hse.photochecker.repository.write.UserWriteRepository;

/** Управление пользователями веб-интерфейса (ТЗ, 5.2, 7.1). */
@Service
public class UserService {

    private final UserReadRepository users;
    private final UserWriteRepository usersWrite;
    private final PasswordService passwords;
    private final AuditService audit;

    public UserService(UserReadRepository users, UserWriteRepository usersWrite, PasswordService passwords,
                       AuditService audit) {
        this.users = users;
        this.usersWrite = usersWrite;
        this.passwords = passwords;
        this.audit = audit;
    }

    public List<UserDto> list() {
        return users.findAll().stream().map(UserDto::of).toList();
    }

    @Transactional
    public UserWithPasswordDto create(CreateUserRequest req, long actorId) {
        String login = req.login().trim();
        if (users.findByLogin(login).isPresent()) {
            throw ServiceException.conflict("LOGIN_TAKEN", "Пользователь с логином «" + login + "» уже есть.");
        }
        String temp = passwords.generateTemporary();
        long id = usersWrite.insert(login, req.fullName().trim(), passwords.hash(temp), req.role(), actorId);
        audit.log(actorId, "USER_CREATED", "USER", id, Map.of("login", login, "role", req.role().name()));
        return new UserWithPasswordDto(UserDto.of(get(id)), temp);
    }

    @Transactional
    public UserDto update(long id, UpdateUserRequest req, long actorId) {
        AppUser user = get(id);
        if (user.role() == Role.ADMIN && req.role() != Role.ADMIN) {
            if (id == actorId) {
                throw ServiceException.conflict("SELF_DEMOTE", "Нельзя снять роль администратора с самого себя.");
            }
            requireAnotherActiveAdmin(user);
        }
        usersWrite.update(id, req.fullName().trim(), req.role());
        audit.log(actorId, "USER_UPDATED", "USER", id, Map.of("role", req.role().name()));
        return UserDto.of(get(id));
    }

    @Transactional
    public UserDto setActive(long id, boolean active, long actorId) {
        AppUser user = get(id);
        if (!active) {
            if (id == actorId) {
                throw ServiceException.conflict("SELF_BLOCK", "Нельзя заблокировать самого себя.");
            }
            if (user.role() == Role.ADMIN) {
                requireAnotherActiveAdmin(user);
            }
        }
        usersWrite.setActive(id, active);
        audit.log(actorId, active ? "USER_UNBLOCKED" : "USER_BLOCKED", "USER", id, null);
        return UserDto.of(get(id));
    }

    @Transactional
    public UserWithPasswordDto resetPassword(long id, long actorId) {
        get(id);
        String temp = passwords.generateTemporary();
        usersWrite.updatePassword(id, passwords.hash(temp), true);
        audit.log(actorId, "PASSWORD_RESET", "USER", id, null);
        return new UserWithPasswordDto(UserDto.of(get(id)), temp);
    }

    private AppUser get(long id) {
        return users.findById(id).orElseThrow(() -> ServiceException.notFound("Пользователь не найден."));
    }

    private void requireAnotherActiveAdmin(AppUser user) {
        if (user.active() && users.countActiveAdmins() <= 1) {
            throw ServiceException.conflict("LAST_ADMIN",
                    "Это последний активный администратор. Сначала назначьте администратором другого пользователя.");
        }
    }
}
