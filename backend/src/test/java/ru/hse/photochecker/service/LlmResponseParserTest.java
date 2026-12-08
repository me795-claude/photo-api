package ru.hse.photochecker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import ru.hse.photochecker.dto.CheckItem;

class LlmResponseParserTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    private static String allSuccess(String extra) {
        String[] types = {"format", "quality", "lighting_color", "background", "headwear", "head_position",
                "gaze_expression", "face_eyes", "glasses"};
        StringBuilder sb = new StringBuilder("{\"checks\":[");
        for (int i = 0; i < types.length; i++) {
            sb.append(i == 0 ? "" : ",");
            if (types[i].equals("glasses") && extra != null) {
                sb.append(extra);
            } else {
                sb.append("{\"test_type\":\"").append(types[i]).append("\",\"result\":\"successed\",\"comment\":\"ok\"}");
            }
        }
        return sb.append("]}").toString();
    }

    @Test
    void stripsReasoningAndMarkdown() throws Exception {
        String text = "<think>долгие рассуждения</think>\n```json\n" + allSuccess(null) + "\n```";
        List<CheckItem> checks = LlmResponseParser.parse(text, mapper);
        assertThat(checks).hasSize(9);
        assertThat(checks.get(0).testType()).isEqualTo("format");
        assertThat(checks).allMatch(c -> c.result().equals("successed") && c.comment().isEmpty());
    }

    @Test
    void handlesUnclosedThinkAndTextAroundJson() throws Exception {
        String text = "рассуждаю...</think>Вот результат: " + allSuccess(null) + " Готово.";
        assertThat(LlmResponseParser.parse(text, mapper)).hasSize(9);
    }

    @Test
    void normalizesResultAliasesAndFillsMissingComment() throws Exception {
        String text = allSuccess("{\"test_type\":\"GLASSES\",\"result\":\"FAIL\",\"comment\":\"\"}");
        CheckItem glasses = LlmResponseParser.parse(text, mapper).get(8);
        assertThat(glasses.result()).isEqualTo("failed");
        assertThat(glasses.comment()).isEqualTo("Не пройдена проверка «Очки».");
    }

    @Test
    void acceptsObjectKeyedByTestType() throws Exception {
        String text = "{\"format\":\"passed\",\"quality\":\"passed\",\"lighting_color\":\"passed\",\"background\":\"passed\","
                + "\"headwear\":{\"result\":\"failed\",\"comment\":\"Кепка\"},\"head_position\":\"ok\","
                + "\"gaze_expression\":\"ok\",\"face_eyes\":\"ok\",\"glasses\":\"ok\"}";
        List<CheckItem> checks = LlmResponseParser.parse(text, mapper);
        assertThat(checks.get(4)).isEqualTo(new CheckItem("headwear", "failed", "Кепка"));
    }

    @Test
    void rejectsMissingAndDuplicateItems() {
        String dup = allSuccess("{\"test_type\":\"format\",\"result\":\"successed\",\"comment\":\"\"}");
        assertThatThrownBy(() -> LlmResponseParser.parse(dup, mapper))
                .isInstanceOf(LlmResponseParser.InvalidResponseException.class)
                .hasMessageContaining("повторяется")
                .hasMessageContaining("нет проверок: glasses");
        assertThatThrownBy(() -> LlmResponseParser.parse("Не могу оценить фото", mapper))
                .hasMessageContaining("нет JSON");
        assertThatThrownBy(() -> LlmResponseParser.parse(allSuccess("{\"test_type\":\"glasses\",\"result\":\"maybe\"}"), mapper))
                .hasMessageContaining("недопустимое значение result");
    }
}
