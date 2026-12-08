package ru.hse.photochecker.service;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import ru.hse.photochecker.config.CheckProperties;
import ru.hse.photochecker.dto.CheckItem;
import ru.hse.photochecker.dto.LocalChecksResult;
import ru.hse.photochecker.dto.TestType;

/**
 * Проверки, которые надёжнее посчитать кодом, чем спрашивать у LLM (перенос из прототипа).
 * Они только ужесточают итог: не пройдена проверка кодом — пункт failed, даже если LLM ответила successed.
 */
@Service
public class LocalChecksService {

    static final double TARGET_ASPECT = 35.0 / 45.0; // ширина / высота
    private static final int ANALYSIS_SIDE = 512;

    private final CheckProperties props;

    public LocalChecksService(CheckProperties props) {
        this.props = props;
    }

    /** img — исходное изображение (RGB, повёрнутое по EXIF, до уменьшения). */
    public LocalChecksResult analyze(BufferedImage img) {
        if (!props.localChecks()) {
            return LocalChecksResult.disabled();
        }
        Map<TestType, CheckItem> failures = new EnumMap<>(TestType.class);
        Map<String, Number> metrics = new LinkedHashMap<>();

        // 1. Пропорции кадра 35×45
        int w = img.getWidth();
        int h = img.getHeight();
        double aspect = (double) w / h;
        double deviation = Math.abs(aspect / TARGET_ASPECT - 1.0);
        metrics.put("width", w);
        metrics.put("height", h);
        metrics.put("aspect", round(aspect, 4));
        metrics.put("aspect_deviation", round(deviation, 4));
        if (deviation > props.aspectTolerance()) {
            failures.put(TestType.FORMAT, CheckItem.failed(TestType.FORMAT, String.format(Locale.ROOT,
                    "Пропорции кадра %d×%d (≈%.2f) не соответствуют 35×45 мм (≈0.78) — обрежьте фото по формату 35×45.",
                    w, h, aspect)));
        }

        // Остальные метрики — на уменьшенной копии: быстро и не зависит от разрешения
        BufferedImage small = ImagePreparationService.scaleToFit(img, ANALYSIS_SIDE);
        int sw = small.getWidth();
        int sh = small.getHeight();
        int[] rgb = small.getRGB(0, 0, sw, sh, null, 0, sw);
        double[] gray = new double[rgb.length];
        double satSum = 0;
        double spreadSum = 0;
        for (int i = 0; i < rgb.length; i++) {
            int r = (rgb[i] >> 16) & 0xff;
            int g = (rgb[i] >> 8) & 0xff;
            int b = rgb[i] & 0xff;
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            satSum += max == 0 ? 0 : (double) (max - min) / max;
            spreadSum += Math.abs(r - g) + Math.abs(g - b);
            gray[i] = (r * 299 + g * 587 + b * 114) / 1000; // как яркость L в PIL
        }

        // 2. Цветное ли фото
        double sat = satSum / rgb.length;
        double spread = spreadSum / rgb.length;
        metrics.put("mean_saturation", round(sat, 4));
        metrics.put("channel_spread", round(spread, 2));
        List<String> light = new ArrayList<>();
        if (sat < 0.05 && spread < 6) {
            light.add("Фото чёрно-белое — требуется цветная фотография.");
        }

        // 3. Пересвет и затемнение в зоне лица (центр кадра); белый фон для документов — норма
        int x0 = (int) (sw * 0.28);
        int x1 = (int) (sw * 0.72);
        int y0 = (int) (sh * 0.22);
        int y1 = (int) (sh * 0.70);
        int fw = x1 - x0;
        int fh = y1 - y0;
        long over = 0;
        long under = 0;
        double[] face = new double[Math.max(0, fw * fh)];
        for (int y = 0; y < fh; y++) {
            for (int x = 0; x < fw; x++) {
                double v = gray[(y0 + y) * sw + x0 + x];
                face[y * fw + x] = v;
                if (v >= 248) {
                    over++;
                }
                if (v <= 12) {
                    under++;
                }
            }
        }
        double overFrac = face.length == 0 ? 0 : (double) over / face.length;
        double underFrac = face.length == 0 ? 0 : (double) under / face.length;
        metrics.put("face_overexposed", round(overFrac, 4));
        metrics.put("face_underexposed", round(underFrac, 4));
        if (overFrac > props.overexposedFrac()) {
            light.add("Пересвет: значительная часть лица «выбелена», детали не видны.");
        }
        if (underFrac > props.underexposedFrac()) {
            light.add("Затемнение: значительная часть лица слишком тёмная, детали не видны.");
        }
        if (!light.isEmpty()) {
            failures.put(TestType.LIGHTING_COLOR, CheckItem.failed(TestType.LIGHTING_COLOR, String.join(" ", light)));
        }

        // 4. Резкость: дисперсия лапласиана в зоне лица
        double sharpness = laplacianVariance(face, fw, fh);
        metrics.put("sharpness", round(sharpness, 2));
        if (sharpness < props.blurThreshold()) {
            failures.put(TestType.QUALITY, CheckItem.failed(TestType.QUALITY,
                    "Снимок размыт или не в фокусе — нужна чёткая фотография."));
        }
        return new LocalChecksResult(failures, metrics);
    }

    static double laplacianVariance(double[] g, int w, int h) {
        if (w < 3 || h < 3) {
            return 0;
        }
        double sum = 0;
        double sumSq = 0;
        int n = 0;
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                double lap = -4 * g[y * w + x] + g[(y - 1) * w + x] + g[(y + 1) * w + x] + g[y * w + x - 1] + g[y * w + x + 1];
                sum += lap;
                sumSq += lap * lap;
                n++;
            }
        }
        double mean = sum / n;
        return sumSq / n - mean * mean;
    }

    private static double round(double v, int digits) {
        double k = Math.pow(10, digits);
        return Math.round(v * k) / k;
    }
}
