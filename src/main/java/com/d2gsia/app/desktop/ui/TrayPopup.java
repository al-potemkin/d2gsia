package com.d2gsia.app.desktop.ui;

import com.d2gsia.app.desktop.model.PopupItem;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Custom tray right-click popup menu built on a transparent {@link Stage}.
 * <p>
 * Replaces JavaFX {@code ContextMenu} to gain full control over:
 * <ul>
 *  <li>Screen positioning — shown at the exact AWT click point, converted to
 *      JavaFX logical pixels via the mouse-owning {@code GraphicsDevice} scale.</li>
 *  <li>Hover behavior — CSS {@code .popup-item:hover} handles highlight;
 *      leaving any item immediately clears highlight (no "stuck" state).</li>
 *  <li>Dismiss — {@code focusedProperty} listener hides on any outside click.</li>
 * </ul>
 */
@Slf4j
public class TrayPopup {

    private Stage popup;
    private VBox container;
    private final List<Label> itemLabels = new ArrayList<>();

    /**
     * Must be called on the JavaFX thread once. Creates the popup stage.
     * CSS is loaded from the scene stylesheet list — caller must add styles.
     *
     * @param ownerStage invisible UTILITY stage — popup inherits its platform
     *                   window chain so it never appears in the Windows taskbar
     * @param cssUrl     stylesheet URL applied to the popup scene
     */
    public void build(Stage ownerStage, String cssUrl) {
        popup = new Stage();
        // TRANSPARENT removes the native frame and background;
        // initOwner on a UTILITY stage keeps it off the taskbar.
        popup.initStyle(StageStyle.TRANSPARENT);
        popup.initOwner(ownerStage);
        popup.setAlwaysOnTop(true);

        container = new VBox(0);
        container.getStyleClass().add("tray-popup");
        container.setFillWidth(true);

        Scene scene = new Scene(container);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(cssUrl);
        popup.setScene(scene);

        // Hide when popup loses focus (click anywhere outside)
        popup.focusedProperty().addListener((obs, was, isFocused) -> {
            if (!isFocused) {
                hide();
            }
        });
        log.debug("TrayPopup built");
    }

    /**
     * Rebuilds the visible items. Call whenever labels need to change (language switch).
     *
     * @param items  ordered list of items / separators
     * @param labels map from labelKey → display text
     */
    public void setItems(List<PopupItem> items, Function<String, String> labels) {
        if (container == null) {
            return;
        }
        container.getChildren().clear();
        itemLabels.clear();

        for (PopupItem item : items) {
            if (item.isSeparator()) {
                container.getChildren().add(buildSeparator());
            } else {
                Label row = buildItemRow(labels.apply(item.getLabelKey()), item.getAction());
                itemLabels.add(row);
                container.getChildren().add(row);
            }
        }
    }

    /**
     * Updates a single item label by its position index (0-based, ignoring separators).
     */
    public void updateLabel(int index, String text) {
        if (index >= 0 && index < itemLabels.size()) {
            itemLabels.get(index).setText(text);
        }
    }

    /**
     * Enables or disables a specific item by index.
     */
    public void setItemDisabled(int index, boolean disabled) {
        if (index >= 0 && index < itemLabels.size()) {
            Label label = itemLabels.get(index);
            label.setDisable(disabled);
            if (!disabled) {
                label.getStyleClass().remove("popup-item-hover");
            }
        }
    }

    // ─── Show / Hide ──────────────────────────────────────────────────

    /**
     * Shows the popup with its bottom-left corner at the given logical screen coordinates.
     * <p>
     * Logical coordinates: pass {@code awtX / deviceScaleX} and {@code awtY / deviceScaleY}
     * where scale comes from the AWT {@code GraphicsConfiguration.getDefaultTransform()}.
     * If coordinates result in the menu going off-screen, it is clamped automatically.
     */
    public void showAt(double logicalX, double logicalY) {
        if (popup == null) {
            return;
        }

        // First show off-screen to let JavaFX compute the layout size
        popup.setX(-32000);
        popup.setY(-32000);
        if (!popup.isShowing()) {
            popup.show();
        }
        popup.toFront();

        // After layout is done, reposition: bottom-left of popup at cursor
        Platform.runLater(() -> {
            double h = popup.getHeight();
            double w = popup.getWidth();

            // Clamp within screen: find the screen containing logicalX/logicalY
            Rectangle2D screen = findScreen(logicalX, logicalY);
            double x = Math.min(logicalX, screen.getMaxX() - w);
            x = Math.max(x, screen.getMinX());
            double y = logicalY - h;
            y = Math.max(y, screen.getMinY());

            popup.setX(x);
            popup.setY(y);
            popup.requestFocus();
        });
    }

    public void hide() {
        if (popup != null && popup.isShowing()) {
            popup.hide();
        }
    }

    public void close() {
        if (popup != null) {
            popup.close();
        }
    }

    private Label buildItemRow(String text, Runnable action) {
        Label label = new Label(text);
        label.getStyleClass().add("popup-item");
        label.setMaxWidth(Double.MAX_VALUE);
        label.setCursor(Cursor.HAND);

        label.setOnMouseEntered(event -> {
            if (!label.isDisabled()) {
                label.getStyleClass().add("popup-item-hover");
            }
        });

        label.setOnMouseExited(event ->
                label.getStyleClass().remove("popup-item-hover")
        );

        label.setOnMouseClicked(event -> {
            if (!label.isDisabled() && action != null) {
                hide();
                action.run();
            }
        });
        return label;
    }

    private Region buildSeparator() {
        Region sep = new Region();
        sep.getStyleClass().add("popup-separator");
        sep.setMaxWidth(Double.MAX_VALUE);
        VBox.setMargin(sep, new Insets(3, 0, 3, 0));
        return sep;
    }

    private Rectangle2D findScreen(double x, double y) {
        for (Screen screen : Screen.getScreens()) {
            if (screen.getBounds().contains(x, y)) {
                return screen.getBounds();
            }
        }
        return Screen.getPrimary().getBounds();
    }
}