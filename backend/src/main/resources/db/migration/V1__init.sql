-- Схема сервиса проверки фото на пропуск (ТЗ, раздел 6)

-- Пользователи веб-интерфейса (администраторы и наблюдатели)
CREATE TABLE app_user (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    login                VARCHAR(64)  NOT NULL,
    full_name            VARCHAR(200) NOT NULL DEFAULT '',
    password_hash        VARCHAR(100) NOT NULL,
    role                 VARCHAR(16)  NOT NULL CHECK (role IN ('ADMIN', 'VIEWER')),
    must_change_password BOOLEAN      NOT NULL DEFAULT TRUE,
    is_active            BOOLEAN      NOT NULL DEFAULT TRUE,
    failed_attempts      INTEGER      NOT NULL DEFAULT 0,
    locked_until         TIMESTAMPTZ,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by           BIGINT REFERENCES app_user (id),
    last_login_at        TIMESTAMPTZ
);
CREATE UNIQUE INDEX ux_app_user_login ON app_user (lower(login));

-- Подключённые системы, которым разрешён доступ к API
CREATE TABLE client_system (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code               VARCHAR(64)  NOT NULL,
    name               VARCHAR(200) NOT NULL,
    description        TEXT         NOT NULL DEFAULT '',
    contact            VARCHAR(200) NOT NULL DEFAULT '',
    secret_hash        VARCHAR(100),
    secret_prefix      VARCHAR(8),
    secret_rotated_at  TIMESTAMPTZ,
    is_active          BOOLEAN      NOT NULL DEFAULT TRUE,
    rate_limit_per_min INTEGER      NOT NULL DEFAULT 60 CHECK (rate_limit_per_min > 0),
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_client_system_code ON client_system (lower(code));

-- История запросов на проверку фото
CREATE TABLE check_request (
    id               UUID PRIMARY KEY,
    client_system_id BIGINT REFERENCES client_system (id),
    source           VARCHAR(16)  NOT NULL CHECK (source IN ('API', 'WEB_TEST')),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    finished_at      TIMESTAMPTZ,
    duration_ms      INTEGER,
    status           VARCHAR(16)  NOT NULL CHECK (status IN ('SUCCESS', 'ERROR')),
    overall          VARCHAR(16)  CHECK (overall IN ('successed', 'failed')),
    checks           JSONB,
    llm_checks       JSONB,
    local_checks     JSONB,
    error_message    TEXT,
    photo_ref        VARCHAR(500),
    photo_sha256     CHAR(64),
    file_name        VARCHAR(255),
    file_size        BIGINT,
    content_type     VARCHAR(100),
    llm_model        VARCHAR(100),
    llm_request_id   VARCHAR(200),
    client_ip        VARCHAR(45)
);
CREATE INDEX ix_check_request_created ON check_request (created_at DESC);
CREATE INDEX ix_check_request_system ON check_request (client_system_id, created_at DESC);
CREATE INDEX ix_check_request_result ON check_request (status, overall, created_at DESC);

-- Журнал действий пользователей веб-интерфейса
CREATE TABLE audit_log (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT REFERENCES app_user (id),
    action      VARCHAR(64) NOT NULL,
    object_type VARCHAR(32),
    object_id   VARCHAR(64),
    details     JSONB,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_log_created ON audit_log (created_at DESC);
