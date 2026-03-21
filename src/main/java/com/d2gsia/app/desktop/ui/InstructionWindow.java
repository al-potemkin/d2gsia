package com.d2gsia.app.desktop.ui;

import com.d2gsia.app.desktop.service.LanguageService;
import com.d2gsia.app.desktop.util.ReadFileUtil;
import com.d2gsia.app.desktop.util.UrlValidator;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;
import lombok.extern.slf4j.Slf4j;

import java.util.Objects;

@Slf4j
public class InstructionWindow {

    private static final String CFG_PATH = "...\\Steam\\steamapps\\common\\dota 2 beta\\game\\dota\\cfg\\gamestate_integration\\gamestate_integration_d2gsia.cfg";
    private static final String GITHUB_URL = "https://github.com/MrBean355/dota2-gsi/wiki/Dota-2-Setup";
    private static final double W = 740.0;
    private static final double H = 720.0;

    private final LanguageService languageService;
    private ScrollPane mainScroll;
    private double dragX, dragY;
    private Stage stage;

    public InstructionWindow(LanguageService languageService) {
        this.languageService = languageService;
    }

    public void show(Stage owner) {
        log.info("Opening Instruction window");
        if (stage != null && stage.isShowing()) {
            stage.toFront();
            return;
        }

        stage = new Stage();
        stage.initStyle(StageStyle.UNDECORATED);
        stage.setResizable(false);
        stage.setMinHeight(H);
        stage.setMaxHeight(H);
        stage.setMinWidth(W);
        stage.setMaxWidth(W);
        stage.setHeight(H);
        stage.setWidth(W);

        // Modal — blocks owner window while open (same as About)
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        }

        VBox root = buildRoot();
        Scene scene = new Scene(root, W, H);
        ReadFileUtil.loadCSS(scene, InstructionWindow.class);
        stage.setScene(scene);
        enableDrag(root);
        stage.show();

        // Reset scroll to top after layout pass
        Platform.runLater(() -> {
            scene.getRoot().requestFocus();
            if (mainScroll != null) {
                mainScroll.setVvalue(0);
                mainScroll.setHvalue(0);
            }
        });
    }

    // ─── Root ──────────────────────────────────────────────────────────

    private VBox buildRoot() {
        VBox root = new VBox(0, buildTitleBar(), buildScroll());
        root.getStyleClass().add("main-container");
        root.setFillWidth(true);
        VBox.setVgrow(root.getChildren().get(1), Priority.ALWAYS);
        return root;
    }

    // ─── Title Bar ─────────────────────────────────────────────────────

    private HBox buildTitleBar() {
        HBox bar = new HBox(0);
        bar.getStyleClass().add("title-bar");
        bar.setAlignment(Pos.CENTER_LEFT);

        Label d2 = logo("D2", false);
        Label gsi = logo("GSI", true);
        Label a = logo("A", false);
        Label sep = new Label("  ·  " + languageService.get("instr.title"));
        sep.getStyleClass().add("instr-title-label");

        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);

        Button closeBtn = new Button("✕");
        closeBtn.getStyleClass().addAll("title-bar-btn", "title-bar-btn-close");
        closeBtn.setFocusTraversable(false);
        closeBtn.setOnAction(event -> stage.close());

        bar.getChildren().addAll(d2, gsi, a, sep, grow, closeBtn);
        return bar;
    }

    private Label logo(String t, boolean accent) {
        Label label = new Label(t);
        label.getStyleClass().add("title-bar-logo");
        if (accent) label.getStyleClass().add("title-bar-accent");
        return label;
    }

    // ─── Scroll ────────────────────────────────────────────────────────

    private ScrollPane buildScroll() {
        VBox content = new VBox(18);
        content.setPadding(new Insets(22, 28, 22, 28));
        content.setFillWidth(true);
        content.getChildren().addAll(
                buildIntroBlock(),
                buildStep1Block(),
                buildStep2HeaderBlock(),
                buildPreGameBlock(),
                buildPostGameBlock()
        );

        ScrollPane scrollPane = new ScrollPane(content);
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.getStyleClass().add("instr-scroll");
        VBox.setVgrow(scrollPane, Priority.ALWAYS);
        mainScroll = scrollPane;
        return scrollPane;
    }

    // ─── Blocks ────────────────────────────────────────────────────────

    private VBox buildIntroBlock() {
        return vBlock(body(languageService.get("instr.intro")));
    }

    private VBox buildStep1Block() {
        return vBlock(
                sectionHeader(languageService.get("instr.setup.header")),
                body(languageService.get("instr.setup.body")),
                subHeader(languageService.get("instr.cfg.path.label")),
                buildCopyablePath(CFG_PATH),
                subHeader(languageService.get("instr.cfg.header")),
                buildCodeBlock(ReadFileUtil.loadResourceText("examples/config.cfg")),
                buildGithubLink()
        );
    }

    private VBox buildStep2HeaderBlock() {
        return vBlock(
                sectionHeader(languageService.get("instr.states.header")),
                body(languageService.get("instr.states.body"))
        );
    }

    private VBox buildPreGameBlock() {
        return vBlock(
                sectionHeader(languageService.get("instr.pregame.header")),
                body(languageService.get("instr.pregame.body")),
                subHeader(languageService.get("instr.pregame.example")),
                buildImage(),
                subHeader(languageService.get("instr.pregame.json.header")),
                buildCodeBlock(ReadFileUtil.loadResourceText("examples/pregame_response.json"))
        );
    }

    private VBox buildPostGameBlock() {
        return vBlock(
                sectionHeader(languageService.get("instr.postgame.header")),
                body(languageService.get("instr.postgame.body")),
                buildCodeBlock(ReadFileUtil.loadResourceText("examples/postgame_response.json"))
        );
    }

    // ─── Image — centered, clickable (opens full size) ─────────────────

    private Node buildImage() {
        Image img;
        try {
            img = new Image(Objects.requireNonNull(getClass().getResourceAsStream("/images/scoreboard_example.jpg")));
        } catch (Exception e) {
            log.warn("Could not load scoreboard image: {}", e.getMessage());
            return body("[image not found]");
        }

        ImageView iv = new ImageView(img);
        iv.setFitWidth(140);
        iv.setPreserveRatio(true);
        iv.setStyle("-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.35), 8, 0, 0, 2);");
        iv.setCursor(Cursor.HAND);

        Label hint = new Label(languageService.get("instr.img.hint"));
        hint.setStyle("-fx-font-size: 9px; -fx-text-fill: #3a4252; -fx-padding: 2 0 0 0;");

        VBox imgBox = new VBox(4, iv, hint);
        imgBox.setAlignment(Pos.CENTER);

        HBox wrapper = new HBox(imgBox);
        wrapper.setAlignment(Pos.CENTER);
        wrapper.setPadding(new Insets(4, 0, 8, 0));

        iv.setOnMouseClicked(event -> openImageFullSize(img));
        hint.setOnMouseClicked(event -> openImageFullSize(img));
        return wrapper;
    }

    private void openImageFullSize(Image img) {
        Stage popup = new Stage();
        popup.initStyle(StageStyle.UNDECORATED);
        popup.initOwner(stage);
        popup.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (Boolean.FALSE.equals(isFocused)) {
                popup.close();
            }
        });

        ImageView iv = new ImageView(img);
        iv.setPreserveRatio(true);
        iv.setFitHeight(600);

        StackPane pane = new StackPane(iv);
        pane.setStyle("-fx-background-color: #0a0c10; -fx-padding: 12;");
        pane.setCursor(javafx.scene.Cursor.HAND);
        pane.setOnMouseClicked(event -> popup.close());

        Scene scene = new Scene(pane);
        scene.setFill(Color.web("#0a0c10"));
        popup.setScene(scene);
        popup.show();
    }

    // ─── Copy button overlay inside code block ──────────────────────────
    //
    //  ┌─────────────────────────────────────────┐
    //  │ code text …                        [ ]  │  ← overlay button top-right
    //  │ …                                       │
    //  └─────────────────────────────────────────┘

    private Node buildCodeBlock(String code) {
        TextArea area = new TextArea(code);
        area.getStyleClass().add("instr-code-area");
        area.setEditable(false);
        area.setWrapText(false);
        int lines = (int) code.lines().count();
        area.setPrefRowCount(Math.min(Math.max(lines, 3), 22));

        // Clipboard icon button — overlaid top-right inside the text area
        Button copyBtn = new Button("⎘");
        copyBtn.getStyleClass().add("btn-copy-overlay");
        copyBtn.setFocusTraversable(false);
        copyBtn.setTooltip(new Tooltip(languageService.get("tooltip.copyClipboard")));
        copyBtn.setOnAction(event -> {
            javafx.scene.input.ClipboardContent cc = new javafx.scene.input.ClipboardContent();
            cc.putString(code);
            javafx.scene.input.Clipboard.getSystemClipboard().setContent(cc);
            copyBtn.setText("✓");
            PauseTransition pt = new PauseTransition(Duration.seconds(2));
            pt.setOnFinished(ev -> copyBtn.setText("⎘"));
            pt.play();
        });

        StackPane stack = new StackPane(area, copyBtn);
        StackPane.setAlignment(copyBtn, Pos.TOP_RIGHT);
        StackPane.setMargin(copyBtn, new Insets(6, 8, 0, 0));
        return stack;
    }

    // ─── Clickable GitHub hyperlink ────────────────────────────────────

    private Node buildGithubLink() {
        Label prefix = new Label(languageService.get("instr.cfg.link.prefix"));
        prefix.getStyleClass().add("instr-body");

        Text linkText = new Text(languageService.get("instr.cfg.link.text"));
        linkText.getStyleClass().add("about-link");
        linkText.setStyle("-fx-cursor: hand;");
        linkText.setOnMouseClicked(event -> UrlValidator.openUrl(GITHUB_URL, languageService.get("notify.browserError")));

        HBox row = new HBox(0, prefix, linkText);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    // ─── Copyable path ──────────────────────────────────────────────────

    private Node buildCopyablePath(String path) {
        Label pathLabel = new Label(path);
        pathLabel.getStyleClass().add("instr-path-label");
        pathLabel.setWrapText(true);
        HBox.setHgrow(pathLabel, Priority.ALWAYS);

        Button copyBtn = new Button("⎘");
        copyBtn.getStyleClass().add("btn-copy-inline");
        copyBtn.setFocusTraversable(false);
        copyBtn.setTooltip(new Tooltip(languageService.get("tooltip.copyPath")));
        copyBtn.setOnAction(event -> {
            ClipboardContent cc = new ClipboardContent();
            cc.putString(path);
            Clipboard.getSystemClipboard().setContent(cc);
            copyBtn.setText("✓");
            PauseTransition pt = new PauseTransition(Duration.seconds(1.5));
            pt.setOnFinished(ev -> copyBtn.setText("⎘"));
            pt.play();
        });

        HBox row = new HBox(8, pathLabel, copyBtn);
        row.getStyleClass().add("instr-path-row");
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    // ─── Label helpers ─────────────────────────────────────────────────

    private VBox vBlock(Node... nodes) {
        VBox b = new VBox(8);
        b.setFillWidth(true);
        b.getChildren().addAll(nodes);
        return b;
    }

    private Label sectionHeader(String t) {
        Label label = new Label(t);
        label.getStyleClass().add("instr-section-header");
        label.setWrapText(true);
        return label;
    }

    private Label subHeader(String t) {
        Label label = new Label(t);
        label.getStyleClass().add("instr-sub-header");
        label.setWrapText(true);
        return label;
    }

    private Label body(String t) {
        Label label = new Label(t);
        label.getStyleClass().add("instr-body");
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        return label;
    }

    // ─── Drag + CSS ────────────────────────────────────────────────────

    private void enableDrag(VBox root) {
        root.setOnMousePressed(event -> {
            dragX = event.getSceneX();
            dragY = event.getSceneY();
        });
        root.setOnMouseDragged(event -> {
            stage.setX(event.getScreenX() - dragX);
            stage.setY(event.getScreenY() - dragY);
        });
    }

    public void close() {
        if (stage != null) {
            stage.close();
        }
    }
}