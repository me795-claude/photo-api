# Photo Checker — сервис проверки фото на пропуск

Сервис проверяет фотографию на соответствие 9 требованиям «Требование к фото на пропуск» с помощью LLM и возвращает результат по каждому требованию в JSON. Требования к сервису — [docs/ТЗ.md](docs/ТЗ.md).

| Каталог | Содержимое |
|---|---|
| `backend/` | API-сервис: Java 21, Spring Boot 4.1, Spring Security, MyBatis, Flyway |
| `frontend/` | веб-интерфейс: Angular 22, дизайн-система «Админпанель» (`frontend/src/design-system`) |
| `docs/` | техническое задание |
| `Админпанель/` | исходная дизайн-система |
| `prototype/` | прототип на Python (FastAPI): промпт, проверки кодом, тестовый набор из 25 фото — основа для этапа 2 |

## Что готово (этап 1 из 4)

- Схема БД целиком (пользователи, подключённые системы, история запросов, журнал действий) — Flyway `V1__init.sql`.
- Первичный администратор из `.env` с обязательной сменой пароля при первом входе.
- Вход по логину и паролю: серверная сессия, CSRF, блокировка входа на 15 минут после 5 неудачных попыток.
- Роли `ADMIN` и `VIEWER`; заблокированный пользователь сразу теряет доступ.
- Раздел «Пользователи»: список, создание с временным паролем, изменение роли, блокировка, сброс пароля.
- Каркас интерфейса на дизайн-системе: шапка, боковое меню, тёмная тема, адаптивность.

Дальше: этап 2 — проверка фото (`/api/v1/check`, тестовая страница), этап 3 — системы и история запросов, этап 4 — эксплуатация (ТЗ, раздел 13).

## Запуск в Docker

```bash
cp .env.example .env
```

В `.env` задайте `DB_PASSWORD` и `APP_ADMIN_INITIAL_PASSWORD`, затем:

```bash
docker compose up -d --build
```

Интерфейс — http://localhost:8080 (порт меняется в `APP_PORT`). Войдите как `admin` с паролем из `APP_ADMIN_INITIAL_PASSWORD` — система попросит задать постоянный пароль.

### Сеть Docker

Адрес LLM-шлюза `llm-api.hse.ru` (172.21.211.184) попадает в диапазон 172.16.0.0/12, из которого Docker по умолчанию раздаёт подсети. Если какая-то сеть Docker на машине заняла 172.21.0.0/16, контейнеры не видят шлюз. Поэтому сеть проекта задана явно (`DOCKER_SUBNET=10.21.16.0/24`). Чтобы конфликт не возникал и у других проектов, добавьте в настройки Docker (`/etc/docker/daemon.json` или Docker Desktop → Settings → Docker Engine):

```json
{ "default-address-pools": [{ "base": "10.21.0.0/16", "size": 24 }] }
```

## Разработка

Нужны JDK 21 и Node 24.

```bash
cd backend && ./mvnw test
```

Интеграционные тесты поднимают PostgreSQL 17 внутри процесса (zonky embedded-postgres), Docker не нужен.

```bash
cd backend && DB_URL=jdbc:postgresql://localhost:5432/photochecker DB_USER=... DB_PASSWORD=... APP_ADMIN_INITIAL_PASSWORD=... ./mvnw spring-boot:run
```

```bash
cd frontend && npm ci && npx ng serve
```

Frontend на http://localhost:4200 проксирует `/api` на backend `localhost:8080` (`frontend/proxy.conf.json`).

## API веб-интерфейса (этап 1)

| Метод | Путь | Доступ |
|---|---|---|
| POST | `/api/auth/login`, `/api/auth/logout` | все |
| GET | `/api/auth/me` | вошедший пользователь |
| POST | `/api/auth/change-password` | вошедший пользователь |
| GET, POST | `/api/admin/users` | ADMIN |
| PUT | `/api/admin/users/{id}` | ADMIN |
| POST | `/api/admin/users/{id}/block`, `/unblock`, `/reset-password` | ADMIN |
| GET | `/actuator/health` | все |

Ошибки — `application/problem+json` с полями `code` и `detail` (для формы — ещё `fields`). Swagger UI — `/api/docs` после входа.
