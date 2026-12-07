package ru.hse.photochecker.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ru.hse.photochecker.config.AppProperties;
import ru.hse.photochecker.dto.Role;
import ru.hse.photochecker.repository.read.UserReadRepository;
import ru.hse.photochecker.repository.write.UserWriteRepository;

/**
 * Первичный администратор (ТЗ, 5.2): при первом запуске, когда в базе нет пользователей,
 * создаётся пользователь APP_ADMIN_LOGIN с паролем APP_ADMIN_INITIAL_PASSWORD и обязательной сменой пароля.
 */
@Service
public class AdminBootstrapService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapService.class);

    private final UserReadRepository users;
    private final UserWriteRepository usersWrite;
    private final PasswordService passwords;
    private final AuditService audit;
    private final AppProperties props;

    public AdminBootstrapService(UserReadRepository users, UserWriteRepository usersWrite, PasswordService passwords,
                                 AuditService audit, AppProperties props) {
        this.users = users;
        this.usersWrite = usersWrite;
        this.passwords = passwords;
        this.audit = audit;
        this.props = props;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        String login = props.admin().login();
        String password = props.admin().initialPassword();
        if (login == null || login.isBlank() || password == null || password.isBlank()) {
            throw new IllegalStateException(
                    "В базе нет пользователей: задайте APP_ADMIN_LOGIN и APP_ADMIN_INITIAL_PASSWORD в .env для первого входа.");
        }
        long id = usersWrite.insert(login.trim(), "Администратор сервиса", passwords.hash(password), Role.ADMIN, null);
        audit.log(null, "ADMIN_BOOTSTRAP", "USER", id, null);
        log.info("Создан первичный администратор «{}»; при первом входе потребуется сменить пароль.", login);
    }
}
