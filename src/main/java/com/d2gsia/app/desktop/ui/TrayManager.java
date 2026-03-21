package com.d2gsia.app.desktop.ui;

import com.d2gsia.app.desktop.model.PopupItem;
import com.d2gsia.app.desktop.service.AppService;
import com.d2gsia.app.desktop.service.IconService;
import com.d2gsia.app.desktop.service.LanguageService;
import com.d2gsia.app.desktop.util.ReadFileUtil;
import javafx.application.Platform;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import lombok.extern.slf4j.Slf4j;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.util.List;
import java.util.Optional;

@Slf4j
public class TrayManager {

    // ─── Menu item indices (in non-separator order) ───────────────────
    private static final int IDX_TOGGLE = 0;
    private static final int IDX_QUIT = 4;

    private final TrayPopup popup = new TrayPopup();

    private final InstructionWindow instructionWindow;
    private final LanguageService languageService;
    private final IconService iconService;
    private final AboutWindow aboutWindow;
    private final MainWindow mainWindow;
    private final AppService appService;

    private SystemTray systemTray;
    private TrayIcon trayIcon;
    private Stage popupOwner;

    public TrayManager(AppService appService,
                       MainWindow mainWindow,
                       AboutWindow aboutWindow,
                       InstructionWindow instructionWindow,
                       IconService iconService,
                       LanguageService languageService) {
        this.appService = appService;
        this.mainWindow = mainWindow;
        this.aboutWindow = aboutWindow;
        this.instructionWindow = instructionWindow;
        this.iconService = iconService;
        this.languageService = languageService;
    }

    // ─── Initialize ───────────────────────────────────────────────────

    public void initialize() {
        if (!SystemTray.isSupported()) {
            log.error("System tray not supported");
            return;
        }
        log.info("Initializing system tray");
        systemTray = SystemTray.getSystemTray();

        trayIcon = new TrayIcon(iconService.getAwtTrayIcon(), "D2GSIA");
        trayIcon.setToolTip("D2GSIA — Dota 2 GSI Assistant");
        trayIcon.setImageAutoSize(true);

        // Double-click → Settings window
        trayIcon.addActionListener(event -> Platform.runLater(mainWindow::show));

        // Right-click: capture AWT physical cords and hand off to FX thread.
        // We convert physical→logical using the AWT GraphicsDevice that owns
        // the click point, which is correct even for the Hidden-icons overflow panel.
        trayIcon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent event) {
                if (event.isPopupTrigger() || SwingUtilities.isRightMouseButton(event)) {
                    final int awtX = event.getXOnScreen();
                    final int awtY = event.getYOnScreen();
                    double[] logical = awtToLogical(awtX, awtY);
                    Platform.runLater(() -> popup.showAt(logical[0], logical[1]));
                }
            }
        });

        try {
            systemTray.add(trayIcon);
            log.info("Tray icon added");
        } catch (AWTException e) {
            log.error("Failed to add tray icon: {}", e.getMessage(), e);
        }
        Platform.runLater(this::buildPopup);
    }

    private void buildPopup() {
        popupOwner = new Stage();
        popupOwner.initStyle(StageStyle.UTILITY);
        popupOwner.setOpacity(0);
        popupOwner.setHeight(1);
        popupOwner.setWidth(1);
        popupOwner.setX(-32000);
        popupOwner.setY(-32000);
        popupOwner.show();

        popup.build(popupOwner, ReadFileUtil.loadCssFile(TrayManager.class));
        rebuildItems();
        log.debug("TrayPopup ready");
    }

    private void rebuildItems() {
        List<PopupItem> items = List.of(
                PopupItem.of("tray.toggle", this::handleToggle),
                PopupItem.separator(),
                PopupItem.of("tray.settings", () -> Platform.runLater(mainWindow::show)),
                PopupItem.separator(),
                PopupItem.of("tray.instructions", () -> Platform.runLater(this::openInstructions)),
                PopupItem.of("tray.about", () -> Platform.runLater(this::openAbout)),
                PopupItem.separator(),
                PopupItem.of("tray.quit", this::handleQuit)
        );
        popup.setItems(items, key -> {
            if ("tray.toggle".equals(key)) {
                return getToggleLabel();
            }
            return languageService.get(key);
        });
    }

    private void openInstructions() {
        Stage owner = mainWindow.isShowing()
                ? mainWindow.getStage()
                : null;
        instructionWindow.show(owner);
    }

    private void openAbout() {
        Stage owner = mainWindow.isShowing()
                ? mainWindow.getStage()
                : null;
        aboutWindow.show(owner);
    }

    private void handleToggle() {
        if (appService.isTransitioning()) {
            ToastNotification.warning(languageService.get("notify.busy"));
            return;
        }

        if (appService.isRunning()) {
            appService.disable(() -> Platform.runLater(() -> {
                popup.updateLabel(IDX_TOGGLE, languageService.get("tray.enable"));
                ToastNotification.info(languageService.get("tray.notif.disabled"));
                if (mainWindow.isShowing()) {
                    mainWindow.updateStatusIndicator();
                }
            }));
        } else {
            Optional<String> error = appService.enable();
            if (error.isPresent()) {
                ToastNotification.warning(error.get());
                log.warn("Enable blocked: {}", error.get());
            } else {
                popup.updateLabel(IDX_TOGGLE, languageService.get("tray.disable"));
                ToastNotification.success(languageService.get("tray.notif.enabled"));
            }
        }

        Platform.runLater(() -> {
            if (mainWindow.isShowing()) mainWindow.updateStatusIndicator();
        });
    }

    private void handleQuit() {
        log.info("Quit requested");
        popup.hide();

        // 1. Close all UI windows immediately (FX thread)
        Platform.runLater(() -> {
            mainWindow.close();
            instructionWindow.close();
            aboutWindow.close();
            SwingUtilities.invokeLater(this::setQuitDisabled);
        });

        // 2. Stop the GSI server asynchronously.
        //    When stop completes: remove tray icon, then exit FX/JVM.
        if (appService.isRunning()) {
            ToastNotification.info(languageService.get("tray.notif.stopping"));
            appService.disable(this::removeTrayAndExit);    // onDisabled runs on FX thread (see AppService.disable)
        } else {
            removeTrayAndExit();
        }
    }

    /**
     * Removes the system-tray icon and shuts down the FX runtime.
     */
    private void removeTrayAndExit() {
        // AWT calls are safe from the FX thread
        if (systemTray != null && trayIcon != null) {
            systemTray.remove(trayIcon);
            log.info("Tray icon removed");
        }
        popup.close();

        if (popupOwner != null) {
            popupOwner.close();
        }
        Platform.exit();

        // Safety net: force JVM exit after 3 s if Platform.exit() hangs
        Thread guard = new Thread(() -> {
            try {
                Thread.sleep(3000);
            } catch (InterruptedException ignored) {
            }
            log.warn("Force exit via safety-net");
            System.exit(0);
        }, "d2gsia-exit-guard");
        guard.setDaemon(true);
        guard.start();
    }

    // ─── Notifications ────────────────────────────────────────────────

    public void showTrayBalloon(String text) {
        ToastNotification.info(text);
    }

    public void showTrayWarning(String text) {
        ToastNotification.warning(text);
    }

    // ─── Label / state updates ────────────────────────────────────────

    public void updateMenuLabels() {
        Platform.runLater(this::rebuildItems);
    }

    public void updateToggleLabel() {
        Platform.runLater(() -> popup.updateLabel(IDX_TOGGLE, getToggleLabel()));
    }

    public void setToggleDisabled(boolean disabled) {
        Platform.runLater(() -> {
            popup.setItemDisabled(IDX_TOGGLE, disabled);
            popup.updateLabel(IDX_TOGGLE, disabled
                    ? languageService.get("tray.busy")
                    : getToggleLabel()
            );
        });
    }

    private void setQuitDisabled() {
        Platform.runLater(() -> {
            popup.setItemDisabled(IDX_QUIT, true);
            popup.updateLabel(IDX_QUIT, languageService.get("tray.busy"));
        });
    }

    /**
     * Converts AWT physical screen coordinates to JavaFX logical pixels.
     * <p>
     * Uses the {@link GraphicsConfiguration#getDefaultTransform()} of the
     * AWT device that contains the click point. For the Hidden-icons overflow panel
     * the click coordinates may lie outside all normal screen bounds; in that case
     * we fall back to the default device.
     */
    private double[] awtToLogical(int awtX, int awtY) {
        try {
            GraphicsDevice device = null;
            for (GraphicsDevice gd : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
                if (gd.getDefaultConfiguration().getBounds().contains(awtX, awtY)) {
                    device = gd;
                    break;
                }
            }

            if (device == null) {
                device = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
            }
            AffineTransform tx = device.getDefaultConfiguration().getDefaultTransform();
            double sx = tx.getScaleX() > 0 ? tx.getScaleX() : 1.0;
            double sy = tx.getScaleY() > 0 ? tx.getScaleY() : 1.0;
            return new double[]{awtX / sx, awtY / sy};
        } catch (Exception ex) {
            log.warn("awtToLogical fallback: {}", ex.getMessage());
            return new double[]{awtX, awtY};
        }
    }

    private String getToggleLabel() {
        return appService.isRunning()
                ? languageService.get("tray.disable")
                : languageService.get("tray.enable");
    }
}