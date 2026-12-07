package ru.hse.photochecker.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ru.hse.photochecker.config.AppProperties;
import ru.hse.photochecker.dto.AppUser;
import ru.hse.photochecker.dto.SessionUser;
import ru.hse.photochecker.repository.read.UserReadRepository;
import ru.hse.photochecker.repository.write.UserWriteRepository;

/** Вход по логину и паролю с блокировкой после серии неудач; смена собственного пароля. */
@Service
public class AuthService {

    static final String BAD_CREDENTIALS = "Неверный логин или пароль.";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Europe/Moscow"));

    private final UserReadRepository users;
    private final UserWriteRepository usersWrite;
    private final PasswordService passwords;
    private final AuditService audit;
    private final AppProperties props;
    private final Clock clock;

    public AuthService(UserReadRepository users, UserWriteRepository usersWrite, PasswordService passwords,
                       AuditService audit, AppProperties props, Clock clock) {
        this.users = users;
        this.usersWrite = usersWrite;
        this.passwords = passwords;
        this.audit = audit;
        this.props = props;
        this.clock = clock;
    }

    /**
     * Проверяет логин и пароль. Счётчик неудач сохраняется даже при отказе,
     * поэтому метод не откатывает транзакцию на ServiceException.
     */
    @Transactional(propagation = Propagation.REQUIRED, noRollbackFor = ServiceException.class)
    public SessionUser login(String login, String password) {
        AppUser user = users.findByLogin(login.trim()).orElse(null);
        Instant now = clock.instant();
        if (user == null) {
            passwords.spendTime(password);
            throw unauthorized("BAD_CREDENTIALS", BAD_CREDENTIALS);
        }
        if (!user.active()) {
            throw unauthorized("USER_BLOCKED", "Учётная запись заблокирована. Обратитесь к администратору сервиса.");
        }
        if (user.lockedUntil() != null && user.lockedUntil().isAfter(now)) {
            throw unauthorized("LOGIN_LOCKED", "Вход временно заблокирован после серии неудачных попыток. Повторите после "
                    + TIME.format(user.lockedUntil()) + ".");
        }
        if (!passwords.matches(password, user.passwordHash())) {
            int attempts = user.failedAttempts() + 1;
            AppProperties.Security sec = props.security();
            if (attempts >= sec.maxFailedAttempts()) {
                Instant until = now.plus(sec.lockDuration());
                usersWrite.updateFailedAttempts(user.id(), 0, until);
                audit.log(user.id(), "LOGIN_LOCKED", "USER", user.id(), Map.of("until", until.toString()));
                throw unauthorized("LOGIN_LOCKED", "Вход временно заблокирован после серии неудачных попыток. Повторите после "
                        + TIME.format(until) + ".");
            }
            usersWrite.updateFailedAttempts(user.id(), attempts, null);
            throw unauthorized("BAD_CREDENTIALS", BAD_CREDENTIALS);
        }
        usersWrite.registerSuccessfulLogin(user.id(), now);
        audit.log(user.id(), "LOGIN", "USER", user.id(), null);
        return SessionUser.of(user);
    }

    @Transactional
    public SessionUser changePassword(long userId, String currentPassword, String newPassword) {
        AppUser user = users.findById(userId).orElseThrow(() -> ServiceException.notFound("Пользователь не найден."));
        if (!passwords.matches(currentPassword, user.passwordHash())) {
            throw ServiceException.badRequest("BAD_CURRENT_PASSWORD", "Текущий пароль указан неверно.");
        }
        passwords.validateNew(newPassword, user.login(), user.passwordHash());
        usersWrite.updatePassword(userId, passwords.hash(newPassword), false);
        audit.log(userId, "PASSWORD_CHANGED", "USER", userId, null);
        return SessionUser.of(users.findById(userId).orElseThrow());
    }

    /** Актуальное состояние пользователя для проверки сессии; null — пользователь удалён или заблокирован. */
    public SessionUser refresh(long userId) {
        return users.findById(userId).filter(AppUser::active).map(SessionUser::of).orElse(null);
    }

    private static ServiceException unauthorized(String code, String message) {
        return new ServiceException(HttpStatus.UNAUTHORIZED, code, message);
    }
}
