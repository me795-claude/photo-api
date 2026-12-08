package ru.hse.photochecker.dto;

/** Откуда пришёл запрос на проверку. */
public enum CheckSource {
    /** Внешняя система через /api/v1/check. */
    API,
    /** Открытая тестовая страница веб-интерфейса. */
    WEB_TEST
}
