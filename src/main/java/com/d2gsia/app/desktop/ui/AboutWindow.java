package com.d2gsia.app.desktop.ui;

import com.d2gsia.app.desktop.service.LanguageService;
import com.d2gsia.app.desktop.util.ReadFileUtil;
import com.d2gsia.app.desktop.util.UrlValidator;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class AboutWindow {

    private static final String VALVE_WIKI_URL = "https://developer.valvesoftware.com/wiki/Counter-Strike:_Global_Offensive_Game_State_Integration";

    private final LanguageService languageService;

    // UI node refs for live lang updates
    private Label subtitleLabel;
    private Label footerLabel;
    private Text bodyText;
    private Text linkText;

    private double dragOffsetX, dragOffsetY;
    private Stage stage;

    private ChangeListener<LanguageService.Lang> langListener;

    public AboutWindow(LanguageService languageService) {
        this.languageService = languageService;
    }

    public void show(Stage owner) {
        log.info("Opening About window");
        if (stage != null && stage.isShowing()) {
            stage.toFront();
            return;
        }
        buildStage(owner);
        attachLangListener();
        stage.show();
    }

    // ─── Stage ────────────────────────────────────────────────────────

    private void buildStage(Stage owner) {
        stage = new Stage();
        stage.initStyle(StageStyle.UNDECORATED);
        stage.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.setResizable(false);
        stage.setOnHidden(event -> detachLangListener());

        VBox root = buildContent();
        Scene scene = new Scene(root, 430, 310);
        ReadFileUtil.loadCSS(scene, AboutWindow.class);
        stage.setScene(scene);
        enableDrag(root);
    }

    private VBox buildContent() {
        VBox container = new VBox();
        container.getStyleClass().add("about-container");

        HBox titleBar = buildTitleBar();
        VBox logoArea = buildLogoArea();
        Region accentBar = buildAccentBar();
        TextFlow desc = buildDescription();
        footerLabel = buildFooter();
        VBox.setMargin(footerLabel, new Insets(14, 0, 0, 0));

        container.getChildren().addAll(titleBar, logoArea, accentBar, desc, footerLabel);
        return container;
    }

    // ─── Title Bar ─────────────────────────────────────────────────────

    private HBox buildTitleBar() {
        HBox bar = new HBox();
        bar.setAlignment(Pos.CENTER_RIGHT);
        bar.setPadding(new Insets(0, 0, 14, 0));

        Button closeBtn = new Button("✕");
        closeBtn.getStyleClass().addAll("title-bar-btn", "title-bar-btn-close");
        closeBtn.setOnAction(event -> close());
        bar.getChildren().add(closeBtn);
        return bar;
    }

    // ─── Logo: D2 (white) · GSI (red) · A (white) ─────────────────────

    private VBox buildLogoArea() {
        VBox area = new VBox(4);

        HBox nameBox = new HBox(0);
        nameBox.setAlignment(Pos.CENTER_LEFT);

        Label d2 = logoLabel("D2", false);
        Label gsi = logoLabel("GSI", true);   // accent
        Label a = logoLabel("A", false);  // white

        nameBox.getChildren().addAll(d2, gsi, a);

        subtitleLabel = new Label(languageService.get("about.subtitle"));
        subtitleLabel.getStyleClass().add("about-subtitle");

        area.getChildren().addAll(nameBox, subtitleLabel);
        return area;
    }

    private Label logoLabel(String text, boolean accent) {
        Label label = new Label(text);
        label.getStyleClass().add("about-app-name");
        if (accent) {
            label.getStyleClass().add("about-app-name-accent");
        }
        return label;
    }

    // ─── Accent Bar ────────────────────────────────────────────────────

    private Region buildAccentBar() {
        Region bar = new Region();
        bar.getStyleClass().add("accent-bar");
        VBox.setMargin(bar, new Insets(10, 0, 14, 0));
        return bar;
    }

    // ─── Description ───────────────────────────────────────────────────

    private TextFlow buildDescription() {
        bodyText = new Text(languageService.get("about.body"));
        bodyText.getStyleClass().add("about-body");

        linkText = new Text(languageService.get("about.link"));
        linkText.getStyleClass().add("about-link");
        linkText.setStyle("-fx-cursor: hand;");
        linkText.setOnMouseClicked(event -> UrlValidator.openUrl(AboutWindow.VALVE_WIKI_URL, languageService.get("notify.browserError")));

        TextFlow flow = new TextFlow(bodyText, linkText);
        flow.setLineSpacing(2);
        return flow;
    }

    // ─── Footer ────────────────────────────────────────────────────────

    private Label buildFooter() {
        Label label = new Label(languageService.get("about.footer"));
        label.getStyleClass().add("about-footer");
        return label;
    }

    // ─── Language Listener ─────────────────────────────────────────────

    private void attachLangListener() {
        langListener = (obs, oldLang, newLang) -> refreshText();
        languageService.langProperty().addListener(langListener);
        log.debug("About window lang listener attached");
    }

    private void detachLangListener() {
        if (langListener != null) {
            languageService.langProperty().removeListener(langListener);
            langListener = null;
            log.debug("About window lang listener detached");
        }
    }

    private void refreshText() {
        if (subtitleLabel != null) subtitleLabel.setText(languageService.get("about.subtitle"));
        if (bodyText != null) bodyText.setText(languageService.get("about.body"));
        if (linkText != null) linkText.setText(languageService.get("about.link"));
        if (footerLabel != null) footerLabel.setText(languageService.get("about.footer"));
        log.debug("About window text refreshed for lang {}", languageService.getLang());
    }

    private void enableDrag(VBox root) {
        root.setOnMousePressed(event -> {
            dragOffsetX = event.getSceneX();
            dragOffsetY = event.getSceneY();
        });
        root.setOnMouseDragged(event -> {
            stage.setX(event.getScreenX() - dragOffsetX);
            stage.setY(event.getScreenY() - dragOffsetY);
        });
    }

    public void close() {
        if (stage != null) {
            log.info("Closing About window");
            stage.close();
        }
    }
}
