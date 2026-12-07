package ru.hse.photochecker.service;

import org.springframework.http.HttpStatus;

/** Ошибка бизнес-правила: превращается в application/problem+json с кодом и текстом для пользователя. */
public class ServiceException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ServiceException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static ServiceException notFound(String message) {
        return new ServiceException(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
    }

    public static ServiceException conflict(String code, String message) {
        return new ServiceException(HttpStatus.CONFLICT, code, message);
    }

    public static ServiceException badRequest(String code, String message) {
        return new ServiceException(HttpStatus.BAD_REQUEST, code, message);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
