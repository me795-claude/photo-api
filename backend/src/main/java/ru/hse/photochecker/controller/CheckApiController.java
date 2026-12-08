package ru.hse.photochecker.controller;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import ru.hse.photochecker.dto.CheckResponse;
import ru.hse.photochecker.dto.CheckSource;
import ru.hse.photochecker.dto.ClientSystem;
import ru.hse.photochecker.dto.TestType;
import ru.hse.photochecker.dto.TestTypeDto;
import ru.hse.photochecker.service.ClientAuthService;
import ru.hse.photochecker.service.PhotoCheckService;
import ru.hse.photochecker.service.RateLimiter;

/** API для внешних систем (ТЗ, 4.1): аутентификация заголовками X-Client-Id и X-Client-Secret. */
@RestController
@RequestMapping("/api/v1")
public class CheckApiController {

    private final ClientAuthService auth;
    private final PhotoCheckService checks;
    private final RateLimiter limiter;

    public CheckApiController(ClientAuthService auth, PhotoCheckService checks, RateLimiter limiter) {
        this.auth = auth;
        this.checks = checks;
        this.limiter = limiter;
    }

    @PostMapping(value = "/check", consumes = "multipart/form-data")
    public CheckResponse check(@RequestHeader(value = "X-Client-Id", required = false) String clientId,
                               @RequestHeader(value = "X-Client-Secret", required = false) String secret,
                               @RequestPart("file") MultipartFile file,
                               @RequestParam(defaultValue = "false") boolean meta,
                               HttpServletRequest request) throws IOException {
        ClientSystem system = auth.authenticate(clientId, secret, request.getRemoteAddr());
        limiter.acquire("system:" + system.id(), system.rateLimitPerMin(),
                "Превышен лимит запросов системы: " + system.rateLimitPerMin() + " в минуту. Повторите позже.");
        CheckResponse r = checks.check(new PhotoCheckService.CheckInput(file.getBytes(), file.getOriginalFilename(),
                file.getContentType(), CheckSource.API, system, request.getRemoteAddr()));
        return meta ? r : r.withoutMeta();
    }

    @GetMapping("/check/{requestId}")
    public CheckResponse result(@RequestHeader(value = "X-Client-Id", required = false) String clientId,
                                @RequestHeader(value = "X-Client-Secret", required = false) String secret,
                                @PathVariable UUID requestId, HttpServletRequest request) {
        ClientSystem system = auth.authenticate(clientId, secret, request.getRemoteAddr());
        return checks.find(requestId, system);
    }

    @GetMapping("/test-types")
    public List<TestTypeDto> testTypes() {
        return Arrays.stream(TestType.values()).map(TestTypeDto::of).toList();
    }
}
