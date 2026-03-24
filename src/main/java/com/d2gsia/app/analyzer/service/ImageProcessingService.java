package com.d2gsia.app.analyzer.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Iterator;

/**
 * Image processing service before sending to Ollama.
 * <p>
 * Pipeline:
 * <ol>
 *  <li>Cropping — keep the left part (18% of the width), crop 5% of the top, 25% of the bottom</li>
 *  <li>Compression — JPEG with adjustable quality for size reduction</li>
 *  <li>Saving — dump to disk for local testing (optional)</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ImageProcessingService {

    @Value("${image.compression.quality:0.4}")
    private float compressionQuality;

    private final DebugImageService debugImageService;

    /**
     * Processes the image: crops, compresses, and saves locally if necessary.
     *
     * @param rawBytes : The raw image bytes (any format readable by ImageIO)
     * @return the base64-encoded JPEG of the processed image
     */
    public String process(byte[] rawBytes, boolean screenshotSaveEnabled) {
        BufferedImage original = decode(rawBytes);
        log.info("Original image: {}x{}", original.getWidth(), original.getHeight());

        BufferedImage cropped = cropLeftPart(original);
        log.info("After horizontal cropping: {}x{} (18% width left)", cropped.getWidth(), cropped.getHeight());

        BufferedImage croppedVertically = cropTopAndBottom(cropped);
        log.info("After vertical cropping: {}x{} (removed 5% from the top and 25% from the bottom)", croppedVertically.getWidth(), croppedVertically.getHeight());

        byte[] compressed = compress(croppedVertically);
        log.info("Size after compression: {} KB (was ~{} KB)", compressed.length / 1024, rawBytes.length / 1024);

        debugImageService.saveDebugImage(compressed, DebugImageService.CapturedImage.PROCESSED, screenshotSaveEnabled);

        return Base64.getEncoder().encodeToString(compressed);
    }

    // ── Step 1: Crop ───────────────────────────────────────────────────────

    /**
     * Crops the image vertically - leaving the left 18% of the width (82% is removed).
     */
    private BufferedImage cropLeftPart(BufferedImage image) {
        int croppedWidth = (int) (image.getWidth() * 0.18);
        return image.getSubimage(0, 0, croppedWidth, image.getHeight());
    }

    /**
     * Crops the image by height: removes 5% from the top and 25% from the bottom of the original size.
     */
    private BufferedImage cropTopAndBottom(BufferedImage image) {
        int originalHeight = image.getHeight();
        int topCrop = (int) (originalHeight * 0.05);
        int bottomCrop = (int) (originalHeight * 0.25);
        int newHeight = originalHeight - topCrop - bottomCrop;
        return image.getSubimage(0, topCrop, image.getWidth(), newHeight);
    }

    // ── Step 2: Compression ────────────────────────────────────────────────────────

    /**
     * Compresses an image to JPEG with the specified quality.
     */
    private byte[] compress(BufferedImage image) {
        BufferedImage rgbImage = toRgb(image);// JPEG doesn't support transparency - convert to RGB

        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new RuntimeException("JPEG ImageWriter not found - unable to compress image");
        }
        ImageWriter writer = writers.next();

        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(compressionQuality);

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
            writer.setOutput(ios);
            writer.write(null, new javax.imageio.IIOImage(rgbImage, null, null), param);

            return baos.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Error while compressing image: " + e.getMessage());
        } finally {
            writer.dispose();
        }
    }

    /**
     * Converts image to RGB (removes alpha channel for JPEG compatibility).
     */
    private BufferedImage toRgb(BufferedImage image) {
        if (image.getType() == BufferedImage.TYPE_INT_RGB) {
            return image;
        }
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        rgb.createGraphics().drawImage(image, 0, 0, null);
        return rgb;
    }

    // ── Additional ──────────────────────────────────────────────────────

    /**
     * Decodes bytes into a {@link BufferedImage}.
     */
    private BufferedImage decode(byte[] bytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw new RuntimeException("Failed to decode image - unsupported format");
            }
            return image;
        } catch (IOException e) {
            throw new RuntimeException("Error reading image bytes: " + e.getMessage());
        }
    }
}