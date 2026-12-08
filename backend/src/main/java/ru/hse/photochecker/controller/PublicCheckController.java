package ru.hse.photochecker.controller;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import ru.hse.photochecker.config.CheckProperties;
import ru.hse.photochecker.dto.CheckResponse;
import ru.hse.photochecker.dto.CheckSource;
import ru.hse.photochecker.dto.TestType;
import ru.hse.photochecker.dto.TestTypeDto;
import ru.hse.photochecker.service.PhotoCheckService;
import ru.hse.photochecker.service.RateLimiter;

/** Открытая тестовая страница (ТЗ, 4.2, 7.1): без входа, с ограничением частоты по IP; фото не хранится. */
@RestController
@RequestMapping("/api/public")
public class PublicCheckController {

    private final PhotoCheckService checks;
    private final RateLimiter limiter;
    private final CheckProperties props;

    public PublicCheckController(PhotoCheckService checks, RateLimiter limiter, CheckProperties props) {
        this.checks = checks;
        this.limiter = limiter;
        this.props = props;
    }

    @PostMapping(value = "/check", consumes = "multipart/form-data")
    public CheckResponse check(@RequestPart("file") MultipartFile file,
                               @RequestParam(defaultValue = "true") boolean meta,
                               HttpServletRequest request) throws IOException {
        String ip = request.getRemoteAddr();
        limiter.acquire("ip:" + ip, props.publicRateLimitPerMin(),
                "Слишком много проверок с вашего адреса: не больше " + props.publicRateLimitPerMin()
                        + " в минуту. Повторите чуть позже.");
        CheckResponse r = checks.check(new PhotoCheckService.CheckInput(file.getBytes(), file.getOriginalFilename(),
                file.getContentType(), CheckSource.WEB_TEST, null, ip));
        return meta ? r : r.withoutMeta();
    }

    @GetMapping("/test-types")
    public List<TestTypeDto> testTypes() {
        return Arrays.stream(TestType.values()).map(TestTypeDto::of).toList();
    }
}
