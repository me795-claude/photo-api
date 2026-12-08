package ru.hse.photochecker.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ru.hse.photochecker.dto.LlmStatusDto;
import ru.hse.photochecker.service.LlmClient;
import ru.hse.photochecker.service.LlmException;

/** Проверка связи с LLM для пользователей веб-интерфейса: адрес, доступность, наличие модели. */
@RestController
@RequestMapping("/api/admin/llm")
public class LlmStatusController {

    private final LlmClient llm;

    public LlmStatusController(LlmClient llm) {
        this.llm = llm;
    }

    @GetMapping("/status")
    public LlmStatusDto status() {
        try {
            List<String> models = llm.listModels();
            return new LlmStatusDto(llm.chatUrl(), llm.model(), true, models.contains(llm.model()), models, null);
        } catch (LlmException e) {
            return new LlmStatusDto(llm.chatUrl(), llm.model(), false, false, List.of(), e.getMessage());
        }
    }
}
