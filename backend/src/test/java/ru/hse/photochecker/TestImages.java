package ru.hse.photochecker;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Random;

import javax.imageio.ImageIO;

/** Синтетические фото для тестов: цветное «лицо» с текстурой, ч/б и т. п. */
public final class TestImages {

    private TestImages() {
    }

    /** Цветное фото 35×45 с резкой текстурой в центре — проверки кодом его пропускают. */
    public static BufferedImage colorPortrait(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(225, 232, 240));
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(214, 170, 140));
        g.fillOval(w / 4, h / 6, w / 2, (int) (h * 0.6));
        g.dispose();
        Random r = new Random(42);
        for (int y = h / 5; y < h * 3 / 4; y++) {
            for (int x = w / 4; x < w * 3 / 4; x++) {
                int base = img.getRGB(x, y);
                int d = r.nextInt(60) - 30;
                int red = clamp(((base >> 16) & 0xff) + d);
                int green = clamp(((base >> 8) & 0xff) + d);
                int blue = clamp((base & 0xff) + d);
                img.setRGB(x, y, (red << 16) | (green << 8) | blue);
            }
        }
        return img;
    }

    /** То же фото в оттенках серого. */
    public static BufferedImage grayscale(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                int p = src.getRGB(x, y);
                int v = (((p >> 16) & 0xff) * 299 + ((p >> 8) & 0xff) * 587 + (p & 0xff) * 114) / 1000;
                out.setRGB(x, y, (v << 16) | (v << 8) | v);
            }
        }
        return out;
    }

    public static byte[] encode(BufferedImage img, String format) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (!ImageIO.write(img, format, out)) {
                throw new IllegalStateException("нет кодека " + format);
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static byte[] jpeg(BufferedImage img) {
        return encode(img, "jpeg");
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
