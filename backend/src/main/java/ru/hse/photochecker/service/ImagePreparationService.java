package ru.hse.photochecker.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import ru.hse.photochecker.config.CheckProperties;
import ru.hse.photochecker.dto.PreparedImage;

/**
 * Подготовка фото (ТЗ, 3.2): JPEG, PNG или WebP; поворот по EXIF; прозрачность — на белый фон;
 * копия для LLM — не больше imageMaxSide по длинной стороне, JPEG.
 */
@Service
public class ImagePreparationService {

    private static final Set<String> FORMATS = Set.of("jpeg", "png", "webp");

    private final CheckProperties props;

    public ImagePreparationService(CheckProperties props) {
        this.props = props;
        ImageIO.scanForPlugins(); // TwelveMonkeys (WebP, расширенный JPEG) из зависимостей
    }

    public PreparedImage prepare(byte[] data) {
        if (data == null || data.length == 0) {
            throw invalid("EMPTY_FILE", "Файл пустой.");
        }
        DecodedImage decoded = decode(data);
        BufferedImage rgb = toRgb(applyExifOrientation(decoded.image(), data));
        return new PreparedImage(rgb, toJpeg(scaleToFit(rgb, props.imageMaxSide()), props.jpegQuality()), decoded.format());
    }

    private record DecodedImage(BufferedImage image, String format) {
    }

    private DecodedImage decode(byte[] data) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw invalid("NOT_AN_IMAGE", "Файл не является изображением или повреждён. Загрузите фото в формате JPEG, PNG или WebP.");
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (format.equals("jpg")) {
                    format = "jpeg";
                }
                if (!FORMATS.contains(format)) {
                    throw invalid("UNSUPPORTED_FORMAT", "Формат " + format.toUpperCase(Locale.ROOT)
                            + " не поддерживается. Загрузите фото в формате JPEG, PNG или WebP.");
                }
                reader.setInput(in, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > props.maxPixels()) {
                    throw invalid("IMAGE_TOO_LARGE", "Слишком большое разрешение фото: уменьшите его до "
                            + props.maxPixels() / 1_000_000 + " Мп.");
                }
                BufferedImage image = reader.read(0);
                if (image == null || image.getWidth() < 1 || image.getHeight() < 1) {
                    throw invalid("NOT_AN_IMAGE", "Изображение не прочитано: файл повреждён.");
                }
                return new DecodedImage(image, format);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof ServiceException se) {
                throw se;
            }
            throw invalid("NOT_AN_IMAGE", "Файл не является изображением или повреждён. Загрузите фото в формате JPEG, PNG или WebP.");
        }
    }

    /** EXIF Orientation 1–8: фото с телефона часто хранится повёрнутым. */
    private static BufferedImage applyExifOrientation(BufferedImage img, byte[] data) {
        int orientation = 1;
        try {
            Metadata md = ImageMetadataReader.readMetadata(new ByteArrayInputStream(data));
            ExifIFD0Directory dir = md.getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (dir != null && dir.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
                orientation = dir.getInt(ExifIFD0Directory.TAG_ORIENTATION);
            }
        } catch (Exception ignored) {
            // нет EXIF или формат без метаданных
        }
        if (orientation <= 1 || orientation > 8) {
            return img;
        }
        int w = img.getWidth();
        int h = img.getHeight();
        boolean swap = orientation >= 5;
        AffineTransform t = new AffineTransform();
        switch (orientation) {
            case 2 -> { t.translate(w, 0); t.scale(-1, 1); }
            case 3 -> { t.translate(w, h); t.rotate(Math.PI); }
            case 4 -> { t.translate(0, h); t.scale(1, -1); }
            case 5 -> { t.rotate(-Math.PI / 2); t.scale(-1, 1); }
            case 6 -> { t.translate(h, 0); t.rotate(Math.PI / 2); }
            case 7 -> { t.scale(-1, 1); t.translate(-h, 0); t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            case 8 -> { t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            default -> { }
        }
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h,
                img.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(img, t, null);
        g.dispose();
        return out;
    }

    /** RGB без прозрачности: прозрачные области — белый фон. */
    static BufferedImage toRgb(BufferedImage img) {
        if (img.getType() == BufferedImage.TYPE_INT_RGB) {
            return img;
        }
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.drawImage(img, 0, 0, null);
        g.dispose();
        return out;
    }

    /** Уменьшение с сохранением пропорций (только вниз); по шагам вдвое — без «лесенки». */
    public static BufferedImage scaleToFit(BufferedImage img, int maxSide) {
        int w = img.getWidth();
        int h = img.getHeight();
        if (Math.max(w, h) <= maxSide) {
            return img;
        }
        double k = (double) maxSide / Math.max(w, h);
        int tw = Math.max(1, (int) Math.round(w * k));
        int th = Math.max(1, (int) Math.round(h * k));
        BufferedImage cur = img;
        int cw = w;
        int ch = h;
        while (cw / 2 >= tw && ch / 2 >= th) {
            cw /= 2;
            ch /= 2;
            cur = draw(cur, cw, ch);
        }
        return cw == tw && ch == th ? cur : draw(cur, tw, th);
    }

    private static BufferedImage draw(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    static byte[] toJpeg(BufferedImage img, float quality) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ByteArrayOutputStream buf = new ByteArrayOutputStream();
             MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(buf)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.setOutput(out);
            writer.write(null, new IIOImage(img, null, null), param);
            out.flush();
            return buf.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось закодировать JPEG", e);
        } finally {
            writer.dispose();
        }
    }

    private static ServiceException invalid(String code, String message) {
        return new ServiceException(HttpStatus.BAD_REQUEST, code, message);
    }
}
