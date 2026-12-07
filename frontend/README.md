# Frontend — веб-интерфейс Photo Checker

Angular 22, standalone-компоненты, сигналы, без zone.js. Стили — дизайн-система «Админпанель» (`src/design-system`, см. её README).

| Каталог | Содержимое |
|---|---|
| `src/app/core` | типы API, сессия (`AuthService`), guards, перехват 401/403, форматирование дат |
| `src/app/layout` | каркас страницы (AppShell) |
| `src/app/ui` | иконки, drawer, toast |
| `src/app/pages` | страницы: проверка фото, вход, смена пароля, пользователи |

```bash
npm ci
```

```bash
npx ng serve
```

```bash
npx ng test --watch=false
```

```bash
npx ng build
```

Для разработки backend должен работать на `localhost:8080` (прокси — `proxy.conf.json`). В Docker SPA раздаёт nginx (`nginx.conf`) и проксирует `/api` на контейнер `backend`.
