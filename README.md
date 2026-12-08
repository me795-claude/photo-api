# Photo Checker — сервис проверки фото на пропуск

Сервис проверяет фотографию на соответствие 9 требованиям «Требование к фото на пропуск» с помощью LLM и возвращает результат по каждому требованию в JSON. Требования к сервису — [docs/ТЗ.md](docs/ТЗ.md).

| Каталог | Содержимое |
|---|---|
| `backend/` | API-сервис: Java 21, Spring Boot 4.1, Spring Security, MyBatis, Flyway |
| `frontend/` | веб-интерфейс: Angular 22, дизайн-система «Админпанель» (`frontend/src/design-system`) |
| `docs/` | техническое задание |
| `Админпанель/` | исходная дизайн-система |
| `prototype/` | прототип на Python (FastAPI): промпт, проверки кодом, тестовый набор из 25 фото |
| `tools/` | `run_testset.py` — прогон тестового набора через работающий сервис |

## Что готово (этапы 1–3 из 4)

- Схема БД целиком (пользователи, подключённые системы, история запросов, журнал действий) — Flyway `V1__init.sql`.
- Первичный администратор из `.env` с обязательной сменой пароля при первом входе.
- Вход по логину и паролю: серверная сессия, CSRF, блокировка входа на 15 минут после 5 неудачных попыток.
- Роли `ADMIN` и `VIEWER`; заблокированный пользователь сразу теряет доступ.
- Раздел «Пользователи»: список, создание с временным паролем, изменение роли, блокировка, сброс пароля.
- Каркас интерфейса на дизайн-системе: шапка, боковое меню, тёмная тема, адаптивность.
- Проверка фото: `POST /api/v1/check` для внешних систем (заголовки `X-Client-Id` и `X-Client-Secret`) и открытая тестовая страница с результатом списком и в JSON.
- Конвейер: JPEG/PNG/WebP → поворот по EXIF, уменьшение до 1024 px → проверки кодом (пропорции, ч/б, пересвет, затемнение, резкость) → LLM потоком (SSE) → слияние: проверка кодом может только перевести пункт в `failed`.
- Устойчивость к ответам LLM: разбор JSON из markdown и `<think>`, повторный запрос при ответе не по схеме, повторы при 429/5xx, переход `json_schema → json_object → текст`, общий предел времени.
- Каждый запрос записывается в историю (`check_request`) — и успешный, и со сбоем; фото от систем сохраняется в том `photos`, с тестовой страницы — нет.
- Лимиты: на систему (`rate_limit_per_min`), на IP для тестовой страницы, не более `CHECK_MAX_CONCURRENT` одновременных запросов к LLM.

- Раздел «Системы» (ADMIN): подключение, изменение, отключение; секрет — 32 случайных байта в base64url, показывается один раз, в базе — bcrypt-хеш и первые 6 символов; перевыпуск сразу отменяет прежний секрет.
- Раздел «История запросов» (ADMIN и VIEWER): фильтры по системе, статусу, вердикту и периоду (сохраняются в адресе страницы), полоса показателей, 20/50/100 записей на странице, карточка запроса с фото, результатом по пунктам и JSON, выгрузка в XLSX по текущим фильтрам (до 100 000 строк).
- Журнал действий (`audit_log`, без интерфейса): изменения пользователей и систем, перевыпуск секретов, отказы в доступе к API, просмотр фото и выгрузки истории.

Дальше: этап 4 — очистка фото по сроку хранения, мониторинг, инструкция по установке, приёмочные испытания (ТЗ, раздел 13).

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

### Без доступа к LLM-шлюзу

В тестах есть заглушка шлюза на чистом JDK (поток SSE, ответ с `<think>` и markdown, как у настоящей модели):

```bash
MOCK_FAIL=glasses java backend/src/test/java/ru/hse/photochecker/MockLlmServer.java 3000
```

Backend запускается с `LLM_BASE_URL=http://localhost:3000 LLM_API_KEY=any`; `MOCK_FAIL` — какие пункты заглушка вернёт как `failed`.

### Прогон тестового набора

```bash
python3 tools/run_testset.py --url http://localhost:8080
```

25 фото из `prototype/testset` уходят на открытую страницу (скрипт ждёт по `Retry-After`, если сработал лимит); с `PHOTO_CLIENT_ID` и `PHOTO_CLIENT_SECRET` — через API систем. Сравнение с эталоном и отчёт — как в прототипе, отчёт в `tools/results/`.

## API проверки фото

```bash
curl -F file=@photo.jpg -H "X-Client-Id: hr-portal" -H "X-Client-Secret: ..." http://localhost:8080/api/v1/check
```

```json
{
  "requestId": "f804e0d9-b9df-40c0-8f10-aea518bc12bf",
  "overall": "failed",
  "checks": [
    { "test_type": "format", "result": "successed", "comment": "" },
    { "test_type": "glasses", "result": "failed", "comment": "Блики на стёклах закрывают глаза." }
  ]
}
```

В `checks` всегда 9 пунктов в порядке требований (`GET /api/v1/test-types`). `?meta=true` добавляет технические сведения (модель, время, ответ LLM и проверок кодом по отдельности).

| Метод | Путь | Доступ |
|---|---|---|
| POST | `/api/v1/check` (multipart, поле `file`) | система: `X-Client-Id` + `X-Client-Secret` |
| GET | `/api/v1/check/{requestId}` | система — только свои проверки |
| GET | `/api/v1/test-types` | все |
| POST | `/api/public/check`, GET `/api/public/test-types` | тестовая страница (CSRF, лимит на IP) |
| GET | `/api/admin/llm/status` | вошедший пользователь: доступность шлюза и модели |

Новой системе секрет выдаётся в разделе «Системы» — показывается один раз.

| Код | `code` | Когда |
|---|---|---|
| 400 | `NO_FILE`, `EMPTY_FILE`, `NOT_AN_IMAGE`, `UNSUPPORTED_FORMAT`, `IMAGE_TOO_LARGE` | файл не подходит |
| 401 | `INVALID_CLIENT` | нет заголовков, неверный секрет, система отключена |
| 413 | `FILE_TOO_LARGE` | больше `MAX_UPLOAD_MB` |
| 429 | `RATE_LIMIT` | превышен лимит, заголовок `Retry-After` |
| 502 / 504 | `LLM_UNAVAILABLE` / `LLM_TIMEOUT` | LLM не ответила; в ответе есть `requestId` |
| 503 | `BUSY` | очередь к LLM переполнена, `Retry-After` |

## API веб-интерфейса

Период `from`/`to` — моменты времени ISO 8601, полуинтервал `[from, to)`.

| Метод | Путь | Доступ |
|---|---|---|
| POST | `/api/auth/login`, `/api/auth/logout` | все |
| GET | `/api/auth/me` | вошедший пользователь |
| POST | `/api/auth/change-password` | вошедший пользователь |
| GET, POST | `/api/admin/users` | ADMIN |
| PUT | `/api/admin/users/{id}` | ADMIN |
| POST | `/api/admin/users/{id}/block`, `/unblock`, `/reset-password` | ADMIN |
| GET, POST | `/api/admin/systems` | ADMIN |
| PUT | `/api/admin/systems/{id}` | ADMIN |
| POST | `/api/admin/systems/{id}/block`, `/unblock`, `/rotate-secret` | ADMIN |
| GET | `/api/admin/history` (`systemId`, `source`, `status`, `overall`, `from`, `to`, `page`, `size`) | ADMIN, VIEWER |
| GET | `/api/admin/history/stats`, `/export` (те же фильтры, XLSX) | ADMIN, VIEWER |
| GET | `/api/admin/history/{id}`, `/{id}/photo`, `/api/admin/history/systems` | ADMIN, VIEWER |
| GET | `/actuator/health` | все |

Ошибки — `application/problem+json` с полями `code` и `detail` (для формы — ещё `fields`). Swagger UI — `/api/docs` после входа.
