package ru.hse.photochecker.dto;

import java.util.Arrays;
import java.util.Optional;

/** Пункты проверки (ТЗ, 3.1; документ «Требование к фото на пропуск»). Порядок — как в ответе. */
public enum TestType {
    FORMAT("format", "Формат и пропорции", "Формат 3,5×4,5, лицо занимает 70–80 % кадра"),
    QUALITY("quality", "Качество снимка", "Резкое изображение без шумов, артефактов и повреждений"),
    LIGHTING_COLOR("lighting_color", "Свет, контраст и цвет", "Цветное фото, ровное освещение без пересвета и теней"),
    BACKGROUND("background", "Фон", "Однотонный светлый фон без посторонних предметов"),
    HEADWEAR("headwear", "Головной убор", "Без головного убора (кроме религиозных, лицо открыто)"),
    HEAD_POSITION("head_position", "Положение головы", "Голова прямо, анфас, без наклона и поворота"),
    GAZE_EXPRESSION("gaze_expression", "Взгляд и выражение лица", "Взгляд в камеру, нейтральное выражение, рот закрыт"),
    FACE_EYES("face_eyes", "Лицо и глаза", "Лицо и глаза открыты, волосы не закрывают глаза"),
    GLASSES("glasses", "Очки", "Без тёмных стёкол и бликов, оправа не закрывает глаза");

    private final String code;
    private final String title;
    private final String description;

    TestType(String code, String title, String description) {
        this.code = code;
        this.title = title;
        this.description = description;
    }

    public String code() {
        return code;
    }

    public String title() {
        return title;
    }

    public String description() {
        return description;
    }

    public static Optional<TestType> byCode(String code) {
        return Arrays.stream(values()).filter(t -> t.code.equals(code)).findFirst();
    }
}
