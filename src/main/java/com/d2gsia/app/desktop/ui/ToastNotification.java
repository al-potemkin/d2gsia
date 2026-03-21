package com.d2gsia.app.desktop.ui;

import com.d2gsia.app.desktop.util.ReadFileUtil;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.shape.Rectangle;
import javafx.stage.Popup;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import javafx.util.Duration;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Styled toast notification using {@link Popup}.
 * <p>
 * {@code Popup} is a lightweight window not managed by the OS window manager —
 * it is <b>never shown in the Windows taskbar</b>, regardless of owner or style.
 * Shown bottom-right, auto-dismisses, stacks when multiple are active.
 */
@Slf4j
public class ToastNotification {

    private enum Type {INFO, SUCCESS, WARNING, ERROR}

    private static final double W = 320.0;
    private static final double TOAST_H = 56.0;
    private static final double SLIDE_DX = 20.0;
    private static final Duration ANIM_IN = Duration.millis(220);
    private static final Duration ANIM_OUT = Duration.millis(280);
    private static final Duration DEFAULT_HOLD = Duration.seconds(4.5);
    private static final double MARGIN = 16.0;
    private static final double STACK_GAP = 8.0;

    private static final AtomicInteger activeCount = new AtomicInteger(0);

    /**
     * Preferred anchor window for Popup.show().
     * Set it to the main app window on startup so Popup has a valid owner.
     */
    @Setter
    private static Window anchorWindow;

    /**
     * Creates and shows an invisible UTILITY stage that serves as the permanent
     * Popup anchor. Must be called on the FX thread before any toast is shown.
     * UTILITY windows are excluded from the Windows taskbar.
     */
    public static void initOwner() {
        if (anchorWindow != null) return;
        Stage owner = new Stage();
        owner.initStyle(StageStyle.UTILITY);
        owner.setOpacity(0);
        owner.setHeight(1);
        owner.setWidth(1);
        owner.setX(-32000);
        owner.setY(-32000);
        owner.show();
        anchorWindow = owner;
    }

    public static void info(String message) {
        show(message, Type.INFO);
    }

    public static void success(String message) {
        show(message, Type.SUCCESS);
    }

    public static void warning(String message) {
        show(message, Type.WARNING);
    }

    public static void error(String message) {
        show(message, Type.ERROR);
    }

    private static void show(String message, Type type) {
        Platform.runLater(() -> showOnFxThread(message, type));
    }

    private static void showOnFxThread(String message, Type type) {
        String typeClass = "toast-" + type.name().toLowerCase();

        // ─ Layout ─────────────────────────────────────────────────────
        Rectangle bar = new Rectangle(3, TOAST_H - 16);
        bar.getStyleClass().add("toast-bar");
        bar.setArcHeight(3);
        bar.setArcWidth(3);

        Label msgLbl = new Label(message);
        msgLbl.getStyleClass().add("toast-msg");
        msgLbl.setWrapText(true);
        msgLbl.setMaxWidth(240);

        HBox body = new HBox(10, msgLbl);
        body.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(msgLbl, Priority.ALWAYS);

        HBox root = new HBox(10, bar, body);
        root.getStyleClass().addAll("toast-root", typeClass);
        root.setAlignment(Pos.CENTER_LEFT);
        root.setPadding(new Insets(12, 16, 12, 12));
        root.setPrefWidth(W);
        root.setMaxWidth(W);
        root.getStylesheets().add(ReadFileUtil.loadCssFile(ToastNotification.class));

        // ─ Popup — NOT a Stage, never registered in OS taskbar ────────
        Popup popup = new Popup();
        popup.setAutoFix(false);
        popup.setAutoHide(false);
        popup.setHideOnEscape(false);
        popup.getContent().add(root);

        // ─ Position bottom-right, stacked upward ──────────────────────
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        int slot = activeCount.getAndIncrement();
        double x = screen.getMaxX() - W - MARGIN;
        double y = screen.getMaxY() - MARGIN - TOAST_H - slot * (TOAST_H + STACK_GAP);

        Window owner = resolveOwner();
        if (owner == null) {
            log.warn("No visible window for Popup anchor — dropping toast: {}", message);
            activeCount.decrementAndGet();
            return;
        }
        popup.show(owner, x + SLIDE_DX, y);

        // ─ Animate in ─────────────────────────────────────────────────
        TranslateTransition slide = new TranslateTransition(ANIM_IN, root);
        slide.setFromX(SLIDE_DX);
        slide.setToX(0);

        FadeTransition fadeIn = new FadeTransition(ANIM_IN, root);
        fadeIn.setFromValue(0);
        fadeIn.setToValue(1.0);

        slide.play();
        fadeIn.play();

        root.setOnMouseClicked(event -> dismiss(popup, root));

        PauseTransition hold = new PauseTransition(DEFAULT_HOLD);
        hold.setOnFinished(event -> dismiss(popup, root));
        hold.play();

        popup.setOnHidden(event -> activeCount.decrementAndGet());
    }

    private static void dismiss(Popup popup, HBox root) {
        if (!popup.isShowing()) {
            return;
        }
        FadeTransition fadeOut = new FadeTransition(ANIM_OUT, root);
        fadeOut.setOnFinished(event -> popup.hide());
        fadeOut.setToValue(0);
        fadeOut.play();
    }

    private static Window resolveOwner() {
        if (anchorWindow != null && anchorWindow.isShowing()) {
            return anchorWindow;
        }
        return Window.getWindows().stream()
                .filter(Window::isShowing)
                .findFirst()
                .orElse(null);
    }
}