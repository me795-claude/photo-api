package ru.hse.photochecker.dto;

import java.awt.image.BufferedImage;

/**
 * Фото после подготовки: исходное (RGB, повёрнуто по EXIF) для проверок кодом
 * и уменьшенная JPEG-копия для LLM.
 */
public record PreparedImage(BufferedImage original, byte[] jpegForLlm, String format) {
}
