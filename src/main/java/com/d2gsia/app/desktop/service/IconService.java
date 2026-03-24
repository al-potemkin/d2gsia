package com.d2gsia.app.desktop.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BaseMultiResolutionImage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Loads the application icon from a multi-size {@code icon.ico} file using
 * a manual BMP-in-ICO parser (standard {@code ImageIO} has no ICO reader in the JDK).
 * <p>
 * Place the file at {@code src/main/resources/icons/icon.ico}.
 * Recommended sizes: 16, 20, 24, 32, 40, 48, 64, 128, 256 px.
 */
@Slf4j
@Service
public class IconService {

    private static final String ICO_PATH = "/icons/icon.ico";
    private static final String PNG_PATH = "/icons/tray.png"; // legacy fallback

    private List<BufferedImage> icoFrames;  // All frames loaded once, lazily

    /**
     * Largest loaded frame — AWT TrayIcon with {@code autoSize=true} downscales it.
     */
    public Image getAwtTrayIcon() {
        List<BufferedImage> frames = loadIcoFrames();
        if (!frames.isEmpty()) {
            frames.sort(Comparator.comparingInt(BufferedImage::getWidth));
            return new BaseMultiResolutionImage(frames.toArray(new Image[0]));
        }
        return loadPngAsAwtImage()
                .orElseGet(this::generateFallbackAwtIcon);
    }

    /**
     * All sizes as JavaFX Images for {@code stage.getIcons().addAll(...)}.
     * JavaFX picks the best match for taskbar / Alt+Tab / title bar per DPI.
     */
    public List<javafx.scene.image.Image> getFxIconImages() {
        List<BufferedImage> frames = loadIcoFrames();
        List<javafx.scene.image.Image> result = new ArrayList<>();
        for (BufferedImage frame : frames) {
            try {
                result.add(awtToFx(frame));
            } catch (Exception e) {
                log.warn("AWT→FX failed for {}×{}: {}", frame.getWidth(), frame.getHeight(), e.getMessage());
            }
        }
        if (!result.isEmpty()) {
            return result;
        }
        return loadPngAsJavaFxImage()
                .map(List::of)
                .orElse(Collections.emptyList());
    }

    // ─── ICO parser ───────────────────────────────────────────────────

    private synchronized List<BufferedImage> loadIcoFrames() {
        if (icoFrames != null) {
            return icoFrames;
        }
        icoFrames = new ArrayList<>();

        byte[] data;
        try (InputStream inputStream = getClass().getResourceAsStream(ICO_PATH)) {
            if (inputStream == null) {
                log.info("icon.ico not found at {} — falling back to PNG", ICO_PATH);
                return icoFrames;
            }
            data = inputStream.readAllBytes();
        } catch (IOException e) {
            log.warn("Could not read icon.ico: {}", e.getMessage());
            return icoFrames;
        }

        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);

        // ICO header: 2 reserved + 2 type (=1) + 2 count
        buf.getShort(); // reserved
        short type = buf.getShort();
        if (type != 1) {
            log.warn("Not an ICO file (type={})", type);
            return icoFrames;
        }
        int count = buf.getShort() & 0xFFFF;
        log.debug("ICO: {} frame(s)", count);

        // ICONDIRENTRY layout (16 bytes each):
        //   BYTE  bWidth, bHeight, bColorCount, bReserved  →  4 bytes
        //   WORD  wPlanes, wBitCount                        →  4 bytes  (8 total to skip)
        //   DWORD dwBytesInRes                              →  4 bytes  (image data size)
        //   DWORD dwOffset                                  →  4 bytes  (image data offset)
        int[][] dir = new int[count][2]; // [size, offset]
        for (int i = 0; i < count; i++) {
            buf.get(new byte[8]);                     // skip w/h/colorCount/reserved/planes/bpp
            dir[i][0] = buf.getInt();                 // image data size
            dir[i][1] = buf.getInt();                 // image data offset
        }

        for (int i = 0; i < count; i++) {
            try {
                BufferedImage img = readFrame(data, dir[i][1], dir[i][0]);
                if (img != null) {
                    icoFrames.add(img);
                    log.debug("Frame[{}] {}×{}", i, img.getWidth(), img.getHeight());
                }
            } catch (Exception e) {
                log.warn("Frame[{}] failed: {}", i, e.getMessage());
            }
        }

        if (!icoFrames.isEmpty()) {
            log.info("icon.ico loaded: {} frames ({})",
                    icoFrames.size(),
                    icoFrames.stream()
                            .map(f -> f.getWidth() + "×" + f.getHeight())
                            .reduce((a, b) -> a + ", " + b).orElse(Strings.EMPTY));
        } else {
            log.warn("No frames loaded from icon.ico");
        }
        return icoFrames;
    }

    /**
     * Reads a single ICO frame.
     * Frames are either PNG (starts with PNG magic) or BMP without the 14-byte file header.
     */
    private BufferedImage readFrame(byte[] data, int offset, int size) throws IOException {
        if (data[offset] == (byte) 0x89 && data[offset + 1] == 0x50) {  // PNG magic: 89 50 4E 47
            return ImageIO.read(new ByteArrayInputStream(data, offset, size));
        }
        return readBmpFrame(data, offset, size);    // BMP-in-ICO: BITMAPINFOHEADER starts at offset (no BITMAPFILEHEADER)
    }

    /**
     * Decodes a BMP frame embedded in ICO (no file header, starts with BITMAPINFOHEADER).
     * Supports 32bpp BGRA (most common in modern ICOs) and 24bpp BGR.
     */
    private BufferedImage readBmpFrame(byte[] data, int offset, int size) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(data, offset, size).order(ByteOrder.LITTLE_ENDIAN);

        int headerSize = b.getInt();  // 40 = BITMAPINFOHEADER
        int width = b.getInt();
        int heightRaw = b.getInt();   // may be 2× actual (includes AND mask) and negative for top-down
        b.getShort();                 // planes
        int bpp = b.getShort() & 0xFFFF;
        b.getInt();
        b.getInt();                   // imageSize
        b.getInt();
        b.getInt();                   // X/Y pixels per meter
        b.getInt();
        b.getInt();                   // colors used / important

        boolean topDown = heightRaw < 0;    // height is doubled for ICO (XOR + AND masks); negative = top-down
        int height = Math.abs(heightRaw);
        if (!topDown) height /= 2;  // ICO convention: height = 2× visible height

        if (width <= 0 || height <= 0 || bpp < 1) {
            throw new IOException("Invalid BMP dimensions: " + width + "×" + height + " bpp=" + bpp);
        }
        log.debug("BMP frame: {}×{} bpp={} topDown={}", width, height, bpp, topDown);

        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int dataOffset = offset + headerSize;

        if (bpp == 32) { // Skip colour table for indexed modes (we only handle 32/24 bpp here)
            for (int row = 0; row < height; row++) {
                int y = topDown ? row : (height - 1 - row);
                int rowOff = dataOffset + row * width * 4;
                for (int x = 0; x < width; x++) {
                    int pos = rowOff + x * 4;
                    int b0 = data[pos] & 0xFF; // B
                    int g = data[pos + 1] & 0xFF; // G
                    int r = data[pos + 2] & 0xFF; // R
                    int a = data[pos + 3] & 0xFF; // A
                    img.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b0);
                }
            }
        } else if (bpp == 24) {
            int rowStride = ((width * 3 + 3) / 4) * 4; // padded to 4-byte boundary
            for (int row = 0; row < height; row++) {
                int y = topDown ? row : (height - 1 - row);
                int rowOff = dataOffset + row * rowStride;
                for (int x = 0; x < width; x++) {
                    int pos = rowOff + x * 3;
                    int b0 = data[pos] & 0xFF;
                    int g = data[pos + 1] & 0xFF;
                    int r = data[pos + 2] & 0xFF;
                    img.setRGB(x, y, (0xFF << 24) | (r << 16) | (g << 8) | b0);
                }
            }
        } else {
            img = decodeBmpViaImageIO(data, offset, size); // For other bpp, fall back to wrapping as BMP with a synthesized file header
        }
        return img;
    }

    /**
     * Fallback: synthesize a full BITMAPFILEHEADER so ImageIO can decode unusual bpp values.
     */
    private BufferedImage decodeBmpViaImageIO(byte[] data, int offset, int size) throws IOException {
        // BITMAPFILEHEADER is 14 bytes: BM, fileSize, reserved(4), pixelDataOffset
        int pixelOffset = 14 + 40; // file header + info header
        ByteArrayOutputStream baos = new ByteArrayOutputStream(14 + size);
        DataOutputStream dos = new DataOutputStream(baos);
        dos.write('B');
        dos.write('M');
        dos.writeInt(Integer.reverseBytes(14 + size));
        dos.writeInt(0); // reserved
        dos.writeInt(Integer.reverseBytes(pixelOffset));
        dos.write(data, offset, size);
        return ImageIO.read(new ByteArrayInputStream(baos.toByteArray()));
    }

    // ─── PNG fallback ─────────────────────────────────────────────────

    private Optional<Image> loadPngAsAwtImage() {
        try (InputStream inputStream = getClass().getResourceAsStream(PNG_PATH)) {
            if (inputStream != null) {
                return Optional.ofNullable(ImageIO.read(inputStream));
            }
        } catch (IOException ignored) {
        }
        return Optional.empty();
    }

    private Optional<javafx.scene.image.Image> loadPngAsJavaFxImage() {
        try (InputStream inputStream = getClass().getResourceAsStream(PNG_PATH)) {
            if (inputStream != null) {
                return Optional.of(new javafx.scene.image.Image(inputStream));
            }
        } catch (IOException ignored) {
        }
        return Optional.empty();
    }

    // ─── AWT → JavaFX ─────────────────────────────────────────────────

    private javafx.scene.image.Image awtToFx(BufferedImage awt) throws IOException {
        if (awt.getType() != BufferedImage.TYPE_INT_ARGB) { // Ensure ARGB
            BufferedImage argb = new BufferedImage(awt.getWidth(), awt.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = argb.createGraphics();
            g.drawImage(awt, 0, 0, null);
            g.dispose();
            awt = argb;
        }
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(awt, "PNG", baos);
            return new javafx.scene.image.Image(new ByteArrayInputStream(baos.toByteArray()));
        }
    }

    // ─── Programmatic fallback ────────────────────────────────────────

    private Image generateFallbackAwtIcon() {
        log.info("Generating fallback icon (place icon.ico at {})", ICO_PATH);
        int size = 64;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x0a0c10));
        g.fillOval(0, 0, size, size);
        g.setColor(new Color(0xc8392b));
        g.setStroke(new BasicStroke(3f));
        g.drawOval(3, 3, size - 6, size - 6);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.BOLD, 22));
        FontMetrics fm = g.getFontMetrics();
        String text = "D2";
        g.drawString(text, (size - fm.stringWidth(text)) / 2, (size - fm.getHeight()) / 2 + fm.getAscent());
        g.dispose();
        return img;
    }
}