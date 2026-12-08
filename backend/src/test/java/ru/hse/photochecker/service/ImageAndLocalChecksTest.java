package ru.hse.photochecker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.Duration;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import ru.hse.photochecker.TestImages;
import ru.hse.photochecker.config.CheckProperties;
import ru.hse.photochecker.dto.LocalChecksResult;
import ru.hse.photochecker.dto.PreparedImage;
import ru.hse.photochecker.dto.TestType;

class ImageAndLocalChecksTest {

    private final CheckProperties props = new CheckProperties(1024, 0.9f, 40_000_000L, true, 0.04, 2.0, 0.20, 0.35,
            10, Duration.ofSeconds(60), Duration.ofSeconds(120), 10, "");
    private final ImagePreparationService images = new ImagePreparationService(props);
    private final LocalChecksService local = new LocalChecksService(props);

    @Test
    void goodPortraitPassesLocalChecks() {
        LocalChecksResult r = local.analyze(TestImages.colorPortrait(700, 900));
        assertThat(r.failures()).isEmpty();
        assertThat(r.metrics()).containsKeys("aspect", "mean_saturation", "sharpness", "face_overexposed");
    }

    @Test
    void wrongAspectGrayscaleAndBlurAreDetected() {
        BufferedImage wide = TestImages.colorPortrait(1000, 500);
        assertThat(local.analyze(wide).failures()).containsKey(TestType.FORMAT);

        BufferedImage gray = TestImages.grayscale(TestImages.colorPortrait(700, 900));
        assertThat(local.analyze(gray).failures().get(TestType.LIGHTING_COLOR).comment()).contains("чёрно-белое");

        BufferedImage flat = new BufferedImage(700, 900, BufferedImage.TYPE_INT_RGB); // чёрный кадр без деталей
        LocalChecksResult r = local.analyze(flat);
        assertThat(r.failures()).containsKeys(TestType.QUALITY, TestType.LIGHTING_COLOR);
        assertThat(r.failures().get(TestType.LIGHTING_COLOR).comment()).contains("Затемнение");
    }

    @Test
    void largeImageIsScaledAndTransparencyBecomesWhite() throws Exception {
        BufferedImage argb = new BufferedImage(1400, 1800, BufferedImage.TYPE_INT_ARGB); // полностью прозрачное
        PreparedImage p = images.prepare(TestImages.encode(argb, "png"));
        assertThat(p.format()).isEqualTo("png");
        assertThat(p.original().getRGB(10, 10) & 0xffffff).isEqualTo(0xffffff);
        BufferedImage forLlm = ImageIO.read(new ByteArrayInputStream(p.jpegForLlm()));
        assertThat(forLlm.getWidth()).isEqualTo(796);
        assertThat(forLlm.getHeight()).isEqualTo(1024);
    }

    @Test
    void rejectsNonImagesAndUnsupportedFormats() {
        assertThatThrownBy(() -> images.prepare("не картинка".getBytes()))
                .isInstanceOf(ServiceException.class).extracting("code").isEqualTo("NOT_AN_IMAGE");
        assertThatThrownBy(() -> images.prepare(new byte[0]))
                .isInstanceOf(ServiceException.class).extracting("code").isEqualTo("EMPTY_FILE");
        byte[] gif = TestImages.encode(TestImages.colorPortrait(70, 90), "gif");
        assertThatThrownBy(() -> images.prepare(gif))
                .isInstanceOf(ServiceException.class).extracting("code").isEqualTo("UNSUPPORTED_FORMAT");
    }
}
