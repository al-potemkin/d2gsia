package com.d2gsia.app.analyzer.service;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.WORD;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.INPUT;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.AWTException;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Dota 2 window screenshot capture service on Windows.
 * <p>
 * Algorithm (without user intervention):
 * <ol>
 *  <li>Find Dota 2 window and bring it to the foreground.</li>
 *  <li>Programmatically press the ё/` key.</li>
 *  <li>Take a screenshot of the entire screen.</li>
 *  <li>Programmatically release the ё/` key.</li>
 *  <li>Return the raw PNG bytes - further processing is performed by {@code ImageProcessingService}.</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScreenshotService {

    /**
     * Dota 2 window title.
     */
    private static final String DOTA2_WINDOW_TITLE = "Dota 2";

    /**
     * WinAPI Virtual-Key key code ~/` (VK_OEM_3 = 0xC0).
     */
    private static final int VK_YO = 0xC0;

    /**
     * Pause after {@code SetForegroundWindow} - the OS has time to switch focus.
     */
    @Value("${screenshot.focus-delay-ms:300}")
    private long focusDelayMs;

    /**
     * The pause between pressing a key and taking a screenshot allows the game time to react.
     */
    @Value("${screenshot.key-hold-ms:200}")
    private long keyHoldMs;

    @Value("${screenshot.format:PNG}")
    private String imageFormat;

    @Value("${screenshot.sleep:5000}")
    private long sleepBeforeCapture;

    private final DebugImageService debugImageService;

    /**
     * Activates Dota 2 window, programmatically presses the ё/` key, takes a screenshot, and releases the key.
     *
     * @return the raw bytes of the PNG screenshot
     */
    public byte[] captureScreenOnKeyHold(boolean screenshotSaveEnabled) {
        log.info("Start capturing Dota 2 screenshot.");

        try {
            Thread.sleep(sleepBeforeCapture); // Wait for the match entry animation to complete after character drafting. Set this value higher on slower computers.

            User32 user32 = User32.INSTANCE;
            HWND dota2Hwnd = findDota2Window(user32);
            activateWindow(user32, dota2Hwnd);

            pressKey(VK_YO);
            Thread.sleep(keyHoldMs);

            BufferedImage screenshot = captureFullScreen();
            byte[] imageBytes = encodeToBytes(screenshot);
            debugImageService.saveDebugImage(imageBytes, DebugImageService.CapturedImage.NEW, screenshotSaveEnabled);
            return imageBytes;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Capture interrupted while waiting: ", e);
        } finally {
            releaseKey(VK_YO);
        }
    }

    // ── Step 1: Find and activate the window ────────────────────────────────────────

    /**
     * Iterates over all top-level windows and returns the HWND of Dota 2 window.
     *
     * @throws IllegalStateException if the window is not found
     */
    private HWND findDota2Window(User32 user32) {
        HWND[] result = {null};

        user32.EnumWindows((hwnd, data) -> {
            char[] buf = new char[512];
            user32.GetWindowText(hwnd, buf, buf.length);
            String title = Native.toString(buf).trim();
            if (DOTA2_WINDOW_TITLE.equalsIgnoreCase(title)) {
                result[0] = hwnd;
                return false; // found - stop searching
            }
            return true;
        }, null);

        if (result[0] != null) {
            log.info("Dota 2 window found: {}", result[0]);
            return result[0];
        }
        throw new IllegalStateException("Dota 2 window was not found. Make sure the game is running.");
    }

    /**
     * Brings Dota 2 window to the foreground.
     * <p>
     * Bypass the {@code FOREGROUND_LOCK_TIMEOUT} restriction: temporarily press ALT,
     * which grants our process the right to change the foreground window.
     * {@code AttachThreadInput} additionally binds the thread input queues.
     */
    private void activateWindow(User32 user32, HWND hwnd) throws InterruptedException {
        HWND foreground = user32.GetForegroundWindow();
        if (hwnd.equals(foreground)) {
            log.info("Dota 2 is already in the foreground");
            return;
        }

        // Hack: simulate pressing ALT — Windows grants our process the right to
        // change the foreground window (FOREGROUND_LOCK_TIMEOUT is bypassed this way)
        sendAltKey(true);

        int targetThreadId = user32.GetWindowThreadProcessId(hwnd, null);
        int currentThreadId = Kernel32.INSTANCE.GetCurrentThreadId();
        boolean attached = targetThreadId != currentThreadId && attachThreadInput(user32, targetThreadId, currentThreadId, true);

        try {
            user32.ShowWindow(hwnd, WinUser.SW_RESTORE);
            user32.SetForegroundWindow(hwnd);
            user32.BringWindowToTop(hwnd);
        } finally {
            sendAltKey(false);
            if (attached) {
                attachThreadInput(user32, targetThreadId, currentThreadId, false);
            }
        }

        Thread.sleep(focusDelayMs);
        log.info("Dota 2 window is activated");
    }

    /**
     * Programmatically presses or releases ALT to receive a foreground token.
     * Uses {@code SendInput} with the VK WinAPI code VK_MENU (0x12).
     */
    private void sendAltKey(boolean press) {
        sendInput((short) WinUser.VK_MENU, press);
    }

    private boolean attachThreadInput(User32 user32, int targetThreadId, int currentThreadId, boolean fAttach) {
        return user32.AttachThreadInput(
                new WinDef.DWORD(currentThreadId),
                new WinDef.DWORD(targetThreadId),
                fAttach
        );
    }

    // ── Step 2: Pressing a key via Robot ───────────────────────────────────

    /**
     * Programmatically presses a key via {@code SendInput} with the WinAPI Virtual-Key code.
     */
    private void pressKey(int vkCode) {
        sendInput((short) vkCode, true);
        log.info("Key (VK=0x{}) pressed", Integer.toHexString(vkCode).toUpperCase());
    }

    /**
     * Programmatically releases a key via {@code SendInput} with the WinAPI Virtual-Key code.
     */
    private void releaseKey(int vkCode) {
        sendInput((short) vkCode, false);
        log.info("The key (VK=0x{}) is released", Integer.toHexString(vkCode).toUpperCase());
    }

    /**
     * Sends a keyboard event via {@code SendInput}.
     *
     * @param vkCode WinAPI Virtual-Key code
     * @param press  {@code true} — press, {@code false} — release
     */
    private void sendInput(short vkCode, boolean press) {
        INPUT input = new INPUT();
        input.type = new WinDef.DWORD(INPUT.INPUT_KEYBOARD);
        input.input.setType("ki");
        input.input.ki.wVk = new WORD(vkCode);
        input.input.ki.wScan = new WORD(0);
        input.input.ki.dwFlags = new WinDef.DWORD(press ? 0 : WinUser.KEYBDINPUT.KEYEVENTF_KEYUP);
        input.input.ki.time = new WinDef.DWORD(0);
        User32.INSTANCE.SendInput(new WinDef.DWORD(1), (INPUT[]) input.toArray(1), input.size());
    }

    // ── Step 3: Screen Capture ─────────────────────────────────────────────────
    private BufferedImage captureFullScreen() {
        log.debug("Starting full screen capture.");
        Rectangle screenRect = new Rectangle(Toolkit.getDefaultToolkit().getScreenSize());

        try {
            BufferedImage image = new Robot().createScreenCapture(screenRect);
            log.info("Screenshot successfully captured: {}x{}", image.getWidth(), image.getHeight());

            return image;
        } catch (AWTException e) {
            throw new RuntimeException("Failed to capture screen", e);
        }
    }

    private byte[] encodeToBytes(BufferedImage image) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(image, imageFormat, baos);
            return baos.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Screenshot encoding error: ", e);
        }
    }
}