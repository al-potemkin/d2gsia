package com.d2gsia.app.desktop.ui;

import com.d2gsia.app.desktop.model.AppSettings;
import com.d2gsia.app.desktop.model.GsiSetupResult;
import com.d2gsia.app.desktop.model.SteamLaunchResult;
import com.d2gsia.app.desktop.service.AppService;
import com.d2gsia.app.desktop.service.GsiConfigService;
import com.d2gsia.app.desktop.service.IconService;
import com.d2gsia.app.desktop.service.LanguageService;
import com.d2gsia.app.desktop.service.LanguageService.Lang;
import com.d2gsia.app.desktop.service.OllamaModelRetrievalService;
import com.d2gsia.app.desktop.service.PortCheckService;
import com.d2gsia.app.desktop.service.SettingsService;
import com.d2gsia.app.desktop.service.SteamLaunchService;
import com.d2gsia.app.desktop.util.ReadFileUtil;
import com.d2gsia.app.desktop.util.UrlValidator;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.RotateTransition;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;

import javax.swing.*;
import java.awt.Desktop;
import java.io.File;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

@Slf4j
public class MainWindow {

    // ─── Layout constants ─────────────────────────────────────────────
    private static final double FIELD_H = 36.0;
    private static final double BTN_W = 114.0;
    private static final double W = 490.0;
    private static final double H = 670.0;

    // ─── Timings ──────────────────────────────────────────────────────
    private static final Duration NOTIFY_PAUSE = Duration.seconds(1.3);
    private static final Duration URL_DEBOUNCE = Duration.millis(600);
    private static final Duration REFRESH_DUR = Duration.millis(600);
    private static final Duration NOTIFY_FADE = Duration.seconds(1.5);

    private final OllamaModelRetrievalService ollama;
    private final GsiConfigService gsiConfig;
    private final SettingsService settings;
    private final AppService appService;
    private final LanguageService lang;

    // ─── Pending language (applied on Save) ───────────────────────────
    private Lang pendingLang;

    // ─── Port state ───────────────────────────────────────────────────
    private String lastSavedPort = Strings.EMPTY; // to detect changes on Save

    // ─── Snapshot of persisted values (taken at populate(), used by detectAnyFieldChanged) ─
    private String snapshotDota2Path = Strings.EMPTY;
    private boolean snapshotScreenshotSave = false;
    private String snapshotApiKey = Strings.EMPTY;
    private String snapshotModel = Strings.EMPTY;
    private String snapshotPort = Strings.EMPTY;
    private String snapshotUrl = Strings.EMPTY;
    private boolean snapshotAutoStart = false;
    private Lang snapshotLang = null;

    // ─── Labels ───────────────────────────────────────────────────────
    private Label urlLabel, urlDesc, urlErrorLabel;
    private Label apiKeyLabel, apiKeyDesc;
    private Label modelLabel, modelDesc;
    private Label portLabel, portDesc;
    private Label screenshotSaveLabel;
    private Label autoStartLabel;
    private Label sectionLabel;
    private Label statusLabel;
    private Label dota2Label;
    private Label saveNotif;

    // ─── Buttons ──────────────────────────────────────────────────────
    private Button saveBtn, cancelBtn, browseBtn, openCfgBtn;
    private Button langEnBtn, langUkBtn;

    // ─── Inputs ───────────────────────────────────────────────────────
    private boolean apiKeyRevealed = false;
    private CheckBox screenshotSaveCheck;
    private ComboBox<String> modelCombo;
    private PasswordField apiKeyMasked; // spoiler — shown after Save
    private CheckBox autoStartCheck;
    private TextField apiKeyField;      // actual input (always editable)
    private TextField dota2Field;
    private TextField portField;
    private TextField urlField;
    private Button refreshBtn;
    private Circle statusDot;

    // ─── Animations ───────────────────────────────────────────────────
    private RotateTransition refreshRotate;
    private ProgressIndicator saveSpinner;
    private boolean saveAnimRunning = false;
    private boolean refreshRunning = false;

    // ─── Validation ───────────────────────────────────────────────────
    private PauseTransition urlDebounce;
    private boolean urlDirty = false;

    // ─── Notification ─────────────────────────────────────────────────
    private PauseTransition notifyPause;
    private FadeTransition notifyFade;

    private double dragX, dragY;

    @Setter
    private SteamLaunchService steamLaunchService;
    @Setter
    private InstructionWindow instructionWindow;
    @Setter
    private PortCheckService portCheckService;
    @Setter
    private IconService iconService;
    @Setter
    private TrayManager trayManager;
    @Setter
    private String startupWarning;

    @Getter
    private Stage stage;

    public MainWindow(OllamaModelRetrievalService ollama,
                      GsiConfigService gsiConfig,
                      SettingsService settings,
                      AppService appService,
                      LanguageService lang) {
        this.appService = appService;
        this.gsiConfig = gsiConfig;
        this.settings = settings;
        this.ollama = ollama;
        this.lang = lang;
    }

    // ─── Show ─────────────────────────────────────────────────────────

    public void show() {
        log.info("Opening Settings window");
        if (stage != null && stage.isShowing()) {
            stage.toFront();
            return;
        }

        pendingLang = lang.getLang();
        buildStage();
        populate();
        loadModelsAsync();
        stage.show();
        ToastNotification.setAnchorWindow(stage);
        appService.setStateListener(this::syncControlsWithTransition);
        Platform.runLater(() -> stage.getScene().getRoot().requestFocus());

        if (startupWarning != null) {
            String w = startupWarning;
            startupWarning = null;
            Platform.runLater(() -> notify(w, true));
        }
    }

    // ─── Stage ────────────────────────────────────────────────────────

    private void buildStage() {
        stage = new Stage();
        stage.initStyle(StageStyle.UNDECORATED);
        stage.setResizable(false);
        stage.setMinHeight(H);
        stage.setMaxHeight(H);
        stage.setMinWidth(W);
        stage.setMaxWidth(W);
        stage.setHeight(H);
        stage.setWidth(W);
        stage.setOnCloseRequest(event -> handleClose());

        // Title shown in Alt+Tab switcher and taskbar button
        stage.setTitle("D2GSIA");
        // Multi-size icons: JavaFX picks best fit for taskbar/Alt+Tab/title bar
        if (iconService != null) {
            stage.getIcons().addAll(iconService.getFxIconImages());
        }

        VBox root = buildRoot();
        Scene scene = new Scene(root, W, H);
        ReadFileUtil.loadCSS(scene, MainWindow.class);
        stage.setScene(scene);
        enableDrag(root);
        // Scene-level filter: any mouse press on a non-input node → remove focus
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            Node target = event.getPickResult().getIntersectedNode();
            if (!isFocusableInput(target)) {
                returnFocusToRoot();
            }
        });
    }

    private VBox buildRoot() {
        VBox root = new VBox(0, buildTitleBar(), buildContent());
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

        Label d2 = titleLogo("D2", false);
        Label gsi = titleLogo("GSI", true);
        Label a = titleLogo("A", false);
        HBox st = buildStatus();
        Region grow = growRegion();

        Button infoBtn = titleBtn("ⓘ", false);
        Button minBtn = titleBtn("—", false);
        Button closeBtn = titleBtn("✕", true);
        infoBtn.setFocusTraversable(false);
        infoBtn.getStyleClass().add("title-bar-btn-info");
        infoBtn.setOnAction(event -> handleOpenInstructions());
        minBtn.setOnAction(event -> stage.setIconified(true));
        closeBtn.setOnAction(event -> handleClose());

        bar.getChildren().addAll(d2, gsi, a, st, grow, infoBtn, minBtn, closeBtn);
        HBox.setMargin(st, new Insets(0, 0, 0, 14));
        HBox.setMargin(infoBtn, new Insets(0, 4, 0, 0));
        HBox.setMargin(minBtn, new Insets(0, 4, 0, 0));
        return bar;
    }

    private Label titleLogo(String t, boolean accent) {
        Label label = new Label(t);
        label.getStyleClass().add("title-bar-logo");
        if (accent) {
            label.getStyleClass().add("title-bar-accent");
        }
        return label;
    }

    private Button titleBtn(String t, boolean close) {
        Button b = new Button(t);
        b.getStyleClass().add("title-bar-btn");
        if (close) {
            b.getStyleClass().add("title-bar-btn-close");
        }
        b.setFocusTraversable(false);
        return b;
    }

    private HBox buildStatus() {
        statusDot = new Circle(4);
        statusLabel = new Label();
        statusDot.getStyleClass().add("status-dot");
        statusLabel.getStyleClass().add("status-text");
        syncStatus();
        HBox box = new HBox(6, statusDot, statusLabel);
        box.setAlignment(Pos.CENTER);
        return box;
    }

    // ─── Content ──────────────────────────────────────────────────────

    private VBox buildContent() {
        VBox c = new VBox(0);
        c.getStyleClass().add("content-area");
        c.setFillWidth(true);

        HBox topRow = buildTopRow();
        VBox fields = buildFields();
        Region spacer = new Region();
        spacer.setMinHeight(8);
        spacer.setMaxHeight(8);
        HBox bottom = buildBottomSection();

        VBox.setMargin(topRow, new Insets(0, 0, 14, 0));
        VBox.setMargin(bottom, new Insets(6, 0, 0, 0));

        VBox.setVgrow(fields, Priority.ALWAYS);
        VBox.setVgrow(spacer, Priority.NEVER);
        VBox.setVgrow(bottom, Priority.NEVER);

        c.getChildren().addAll(topRow, fields, spacer, bottom);
        return c;
    }

    private HBox buildTopRow() {
        sectionLabel = new Label(lang.get("section.config"));
        sectionLabel.getStyleClass().add("section-title");
        Region grow = growRegion();
        HBox row = new HBox(0, sectionLabel, grow, buildLangSwitch());
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    // ─── Language Switch ───────────────────────────────────────────────

    private HBox buildLangSwitch() {
        langEnBtn = langBtn("EN");
        langUkBtn = langBtn("UK");
        syncLangBtns();
        langEnBtn.setOnAction(event -> {
            pendingLang = Lang.EN;
            syncLangBtns();
        });
        langUkBtn.setOnAction(event -> {
            pendingLang = Lang.UK;
            syncLangBtns();
        });
        HBox box = new HBox(2, langEnBtn, langUkBtn);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("lang-switch-container");
        return box;
    }

    private Button langBtn(String t) {
        Button b = new Button(t);
        b.getStyleClass().add("lang-btn");
        b.setPrefWidth(40);
        b.setFocusTraversable(false);
        return b;
    }

    private void syncLangBtns() {
        setActive(langEnBtn, pendingLang == Lang.EN);
        setActive(langUkBtn, pendingLang == Lang.UK);
    }

    private void setActive(Button b, boolean active) {
        b.getStyleClass().remove("lang-btn-active");
        if (active) {
            b.getStyleClass().add("lang-btn-active");
        }
    }

    private VBox buildFields() {
        VBox box = new VBox(12);
        box.setFillWidth(true);
        box.getChildren().addAll(
                buildApiKey(),
                buildModel(),
                buildUrl(),
                buildDota2(),
                buildPort(),
                buildAutoStart(),
                buildScreenshotSave()
        );
        return box;
    }

    private VBox buildApiKey() {
        apiKeyLabel = lbl(lang.get("field.apiKey.label"));
        apiKeyField = tf(lang.get("field.apiKey.ph"));
        HBox.setHgrow(apiKeyField, Priority.ALWAYS);

        apiKeyMasked = new PasswordField();
        apiKeyMasked.getStyleClass().add("d2-text-field");
        apiKeyMasked.setEditable(false);
        apiKeyMasked.setFocusTraversable(false);
        apiKeyMasked.setMaxWidth(Double.MAX_VALUE);
        apiKeyMasked.setPrefHeight(FIELD_H);
        apiKeyMasked.setMinHeight(FIELD_H);
        apiKeyMasked.setMaxHeight(FIELD_H);
        apiKeyMasked.setContextMenu(new ContextMenu());
        apiKeyMasked.setVisible(false);
        apiKeyMasked.setManaged(false);
        HBox.setHgrow(apiKeyMasked, Priority.ALWAYS);

        // ── Eye toggle button ──
        Button eyeBtn = new Button("👁");
        eyeBtn.getStyleClass().add("btn-eye");
        eyeBtn.setFocusTraversable(false);
        eyeBtn.setTooltip(new Tooltip("Show / hide key"));
        eyeBtn.setOnAction(event -> toggleApiKeyVisibility(eyeBtn));
        eyeBtn.setVisible(false); // shown only after Save fills the key
        eyeBtn.setManaged(false);

        // Stack: only one of apiKeyField / apiKeyMasked is visible at a time
        HBox inputRow = new HBox(6, apiKeyField, apiKeyMasked, eyeBtn);
        inputRow.setAlignment(Pos.CENTER_LEFT);

        apiKeyDesc = dsc(lang.get("field.apiKey.desc"));
        VBox vbox = new VBox(4, apiKeyLabel, inputRow, apiKeyDesc);
        vbox.setFillWidth(true);
        return vbox;
    }

    private void toggleApiKeyVisibility(Button eyeBtn) {
        apiKeyRevealed = !apiKeyRevealed;
        if (apiKeyRevealed) {
            // Reveal: show real field and give it focus so user can type immediately
            apiKeyMasked.setVisible(false);
            apiKeyMasked.setManaged(false);
            apiKeyField.setVisible(true);
            apiKeyField.setManaged(true);
            eyeBtn.setText("🙈");
            Platform.runLater(() -> {
                apiKeyField.requestFocus();
                apiKeyField.positionCaret(apiKeyField.getText().length()); // no auto-select
            });
        } else {
            // Mask: move focus away FIRST so no auto-focus leak to modelCombo
            returnFocusToRoot();
            apiKeyField.setVisible(false);
            apiKeyField.setManaged(false);
            apiKeyMasked.setVisible(true);
            apiKeyMasked.setManaged(true);
            eyeBtn.setText("👁");
        }
        log.debug("API key visibility: {}", apiKeyRevealed ? "revealed" : "masked");
    }

    /**
     * Enters spoiler mode: hides the editable field, shows the masked one.
     */
    private void enterApiKeySpoilerMode() {
        String key = apiKeyField.getText().trim();
        if (key.isBlank()) return; // nothing to mask
        apiKeyMasked.setText(key);
        apiKeyRevealed = false;
        apiKeyField.setVisible(false);
        apiKeyField.setManaged(false);
        apiKeyMasked.setVisible(true);
        apiKeyMasked.setManaged(true);
        Parent row = apiKeyMasked.getParent();
        if (row instanceof HBox hbox && hbox.getChildren().size() == 3) {
            hbox.getChildren().get(2).setVisible(true);
            hbox.getChildren().get(2).setManaged(true);
        }
        log.debug("API key spoiler mode activated");
    }

    private VBox buildModel() {
        modelLabel = lbl(lang.get("field.model.label"));

        modelCombo = new ComboBox<>();
        modelCombo.getStyleClass().add("d2-combo-box");
        modelCombo.setMaxWidth(Double.MAX_VALUE);
        modelCombo.setPromptText(lang.get("field.model.prompt"));
        modelCombo.setButtonCell(modelBtnCell());
        HBox.setHgrow(modelCombo, Priority.ALWAYS);

        refreshBtn = new Button("↻");
        refreshBtn.getStyleClass().add("refresh-btn");
        refreshBtn.setFocusTraversable(false);
        refreshBtn.setTooltip(new Tooltip("Refresh model list"));
        refreshBtn.setOnAction(event -> handleRefresh());

        refreshRotate = new RotateTransition(REFRESH_DUR, refreshBtn);
        refreshRotate.setByAngle(360);
        refreshRotate.setCycleCount(RotateTransition.INDEFINITE);

        HBox row = new HBox(8, modelCombo, refreshBtn);
        row.setAlignment(Pos.CENTER_LEFT);

        modelDesc = dsc(lang.get("field.model.desc"));
        return fRow(modelLabel, row, modelDesc);
    }

    private ListCell<String> modelBtnCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(modelCombo != null
                            ? modelCombo.getPromptText()
                            : lang.get("field.model.prompt"));
                    setStyle("-fx-text-fill: #353d4d; -fx-font-size: 13px; -fx-background-color: #181c24;");
                } else {
                    setText(item);
                    setStyle("-fx-text-fill: #e8eaf0; -fx-font-size: 13px; -fx-background-color: #181c24;");
                }
            }
        };
    }

    private VBox buildUrl() {
        urlLabel = lbl(lang.get("field.url.label"));

        urlErrorLabel = new Label(lang.get("field.url.error"));
        urlErrorLabel.getStyleClass().add("field-error-inline");
        urlErrorLabel.setVisible(false);
        urlErrorLabel.setManaged(false);

        Region hsp = growRegion();
        HBox header = new HBox(0, urlLabel, hsp, urlErrorLabel);
        header.setAlignment(Pos.CENTER_LEFT);

        urlField = tf(lang.get("field.url.ph"));
        setupUrlValidation();

        urlDesc = dsc(lang.get("field.url.desc"));
        VBox vbox = new VBox(4, header, urlField, urlDesc);
        vbox.setFillWidth(true);
        return vbox;
    }

    private VBox buildDota2() {
        dota2Label = lbl(lang.get("field.dota2Path.label"));

        dota2Field = tf(lang.get("field.dota2Path.ph"));
        dota2Field.setEditable(true);
        HBox.setHgrow(dota2Field, Priority.ALWAYS);

        browseBtn = new Button(lang.get("btn.browse"));
        browseBtn.getStyleClass().add("btn-browse");
        browseBtn.setFocusTraversable(false);
        browseBtn.setOnAction(event -> handleBrowse());

        openCfgBtn = new Button("\uD83D\uDCC4");
        openCfgBtn.getStyleClass().add("btn-open-cfg");
        openCfgBtn.setFocusTraversable(false);
        openCfgBtn.setDisable(true);
        openCfgBtn.setOnAction(event -> handleOpenCfgFile());

        // Sync open-cfg button with dota2Field text.
        // Steam-running check on manual path change is deferred to Save (handleSave),
        // where validation context is complete, to avoid per-keystroke toasts.
        dota2Field.textProperty().addListener((o, oldVal, v) ->
                openCfgBtn.setDisable(v == null || v.isBlank()));

        HBox inputRow = new HBox(8, dota2Field, browseBtn, openCfgBtn);
        inputRow.setAlignment(Pos.CENTER_LEFT);

        VBox vbox = new VBox(4, dota2Label, inputRow);
        vbox.setFillWidth(true);
        return vbox;
    }

    // GSI Port — initially locked; unlocked after dota2 folder is selected

    private VBox buildPort() {
        portLabel = lbl(lang.get("field.port.label"));
        portField = tf(lang.get("field.port.ph"));

        // Always start locked — unlocked by handleBrowse() or populate()
        setPortLocked(true);

        portField.textProperty().addListener((o, old, v) -> {
            if (!v.matches("\\d*")) portField.setText(v.replaceAll("[^\\d]", Strings.EMPTY));
        });

        portDesc = dsc(lang.get("field.port.desc"));
        return fRow(portLabel, portField, portDesc);
    }

    private HBox buildAutoStart() {
        autoStartCheck = new CheckBox();
        autoStartCheck.getStyleClass().add("d2-checkbox");
        autoStartCheck.setFocusTraversable(false);

        autoStartLabel = new Label(lang.get("field.autoStart.label"));
        autoStartLabel.getStyleClass().add("autostart-label");
        autoStartLabel.setWrapText(true);
        autoStartLabel.setOnMouseClicked(event ->
                autoStartCheck.setSelected(!autoStartCheck.isSelected()));

        HBox hbox = new HBox(10, autoStartCheck, autoStartLabel);
        hbox.setAlignment(Pos.CENTER_LEFT);
        return hbox;
    }

    private HBox buildScreenshotSave() {
        screenshotSaveCheck = new CheckBox();
        screenshotSaveCheck.getStyleClass().add("d2-checkbox");
        screenshotSaveCheck.setFocusTraversable(false);

        screenshotSaveLabel = new Label(lang.get("field.screenshots.label"));
        screenshotSaveLabel.getStyleClass().add("autostart-label");
        screenshotSaveLabel.setWrapText(true);
        screenshotSaveLabel.setOnMouseClicked(event ->
                screenshotSaveCheck.setSelected(!screenshotSaveCheck.isSelected()));

        HBox hbox = new HBox(10, screenshotSaveCheck, screenshotSaveLabel);
        hbox.setAlignment(Pos.CENTER_LEFT);
        return hbox;
    }

    // ─── Bottom Section — Notification ABOVE buttons ───────────────────
    //
    //  ┌─────────────────────────────────────────┐
    //  │  Settings saved successfully            │  ← notification row
    //  │                    [Cancel]    [Save]   │  ← button row
    //  └─────────────────────────────────────────┘
    //
    //  Notification uses opacity-only fade (always managed, always visible)
    //  so the button row NEVER shifts position.

    private HBox buildBottomSection() {
        // Notification row — full width, fixed height
        saveNotif = new Label(Strings.EMPTY);
        saveNotif.getStyleClass().add("save-notification");
        saveNotif.setOpacity(0.0);
        saveNotif.setMaxWidth(Double.MAX_VALUE);
        saveNotif.setMinHeight(18);
        saveNotif.setPrefHeight(18);
        saveNotif.setMaxHeight(18);
        saveNotif.setAlignment(Pos.CENTER_LEFT);

        // Button row
        cancelBtn = actionBtn(lang.get("btn.cancel"), "btn-secondary");
        cancelBtn.setOnAction(event -> handleClose());

        saveBtn = actionBtn(lang.get("btn.save"), "btn-primary");
        saveBtn.setOnAction(event -> handleSave());

        // Spinner shown inside button during save
        saveSpinner = new ProgressIndicator(-1);
        saveSpinner.setPrefSize(18, 18);
        saveSpinner.setMaxSize(18, 18);
        saveSpinner.getStyleClass().add("save-btn-spinner");

        // Notification left of buttons — always in layout (opacity-only fade)
        HBox.setHgrow(saveNotif, Priority.ALWAYS);
        HBox bottomRow = new HBox(10, saveNotif, cancelBtn, saveBtn);
        bottomRow.setAlignment(Pos.CENTER_LEFT);
        bottomRow.setMinHeight(FIELD_H);
        bottomRow.setMaxHeight(FIELD_H);
        return bottomRow;
    }

    private Button actionBtn(String text, String styleClass) {
        Button button = new Button(text);
        button.getStyleClass().add(styleClass);
        button.setPrefWidth(BTN_W);
        button.setMinWidth(BTN_W);
        button.setMaxWidth(BTN_W);
        button.setPrefHeight(FIELD_H);
        button.setMinHeight(FIELD_H);
        button.setMaxHeight(FIELD_H);
        return button;
    }

    // ─── URL Validation ────────────────────────────────────────────────

    private void setupUrlValidation() {
        urlDebounce = new PauseTransition(URL_DEBOUNCE);
        urlDebounce.setOnFinished(event -> validateUrl());

        urlField.focusedProperty().addListener((o, was, now) -> {
            if (!now && !urlField.getText().isBlank()) {
                urlDirty = true;
                validateUrl();
            }
        });
        urlField.textProperty().addListener((o, old, v) -> {
            if (urlDirty) {
                urlDebounce.playFromStart();
            }
        });
    }

    // ─── Population ───────────────────────────────────────────────────

    private void populate() {
        AppSettings appSettings = settings.loadSettings();
        log.debug("Populating from settings");

        if (!appSettings.getOllamaApiKey().isBlank()) {
            apiKeyField.setText(appSettings.getOllamaApiKey());
            Platform.runLater(this::enterApiKeySpoilerMode);
        }

        if (!appSettings.getExternalServerUrl().isBlank()) {
            urlField.setText(appSettings.getExternalServerUrl());
        }

        if (!appSettings.getDota2Path().isBlank()) {
            dota2Field.setText(appSettings.getDota2Path());
            if (openCfgBtn != null) {
                openCfgBtn.setDisable(false);
            }
        }
        autoStartCheck.setSelected(appSettings.isAutoStart());
        screenshotSaveCheck.setSelected(appSettings.isScreenshotSaveEnabled());

        // Port state: locked until dota2 path is set
        if (!appSettings.getDota2Path().isBlank()) {
            // Dota 2 path exists — port should be editable
            setPortLocked(false);

            // Read port from cfg file (source of truth); fall back to saved settings
            String cfgPort = gsiConfig.readPortFromCfg(appSettings.getDota2Path()).orElse(Strings.EMPTY);
            String portToUse = cfgPort.isBlank() ? appSettings.getGsiPort() : cfgPort;

            if (!portToUse.isBlank()) {
                portField.setText(portToUse);
                lastSavedPort = portToUse;
                // Sync settings if cfg port differs
                if (!portToUse.equals(appSettings.getGsiPort())) {
                    appSettings.setGsiPort(portToUse);
                    settings.saveSettings(appSettings);
                }
            }
        }
        // else: port stays locked, empty

        // Snapshot current persisted values for change detection
        snapshotScreenshotSave = appSettings.isScreenshotSaveEnabled();
        snapshotUrl = appSettings.getExternalServerUrl();
        snapshotApiKey = appSettings.getOllamaApiKey();
        snapshotModel = appSettings.getSelectedModel();
        snapshotDota2Path = appSettings.getDota2Path();
        snapshotAutoStart = appSettings.isAutoStart();
        snapshotPort = appSettings.getGsiPort();
        snapshotLang = lang.getLang();
    }

    private void loadModelsAsync() {
        CompletableFuture.supplyAsync(ollama::getModels)
                .thenAccept(models -> Platform.runLater(() -> fillModels(models)));
    }

    private void fillModels(List<String> models) {
        modelCombo.setItems(FXCollections.observableArrayList(models));
        modelCombo.setPromptText(lang.get("field.model.prompt"));

        String saved = settings.loadSettings().getSelectedModel();
        if (saved != null && !saved.isBlank() && models.contains(saved)) {
            modelCombo.setValue(saved);
        } else {
            modelCombo.setValue(null);
        }
        modelCombo.setButtonCell(modelBtnCell());
        stopRefreshAnim();
    }

    // ─── Handlers ─────────────────────────────────────────────────────

    private void handleSave() {
        if (!validateAll()) {
            return;
        }

        // Apply language
        if (pendingLang != lang.getLang()) {
            lang.setLang(pendingLang);
            refreshAllText();
        }

        String currentPort = portField.getText().trim();

        // Validate port range before saving
        if (!currentPort.isBlank()) {
            try {
                int portNum = Integer.parseInt(currentPort);
                if (portNum < 1024 || portNum > 49151) {
                    notify(lang.get("notify.port.range"), true);
                    return;
                }
            } catch (NumberFormatException ex) {
                notify(lang.get("notify.port.invalid"), true);
                return;
            }
        }

        // If port changed and cfg exists → update the file
        if (!currentPort.equals(lastSavedPort) && !currentPort.isBlank()) {
            String dota2 = dota2Field.getText().trim();
            if (gsiConfig.cfgExists(dota2)) {
                Optional<String> cfgError = gsiConfig.updatePortInCfg(dota2, currentPort);
                if (cfgError.isPresent()) {
                    notify(lang.get(cfgError.get()), true);
                    return;
                }
                log.info("Updated cfg port to {}", currentPort);
            }
            lastSavedPort = currentPort;
        }

        AppSettings appSettings = settings.loadSettings();
        appSettings.setSelectedModel(modelCombo.getValue() != null ? modelCombo.getValue() : Strings.EMPTY);
        appSettings.setScreenshotSaveEnabled(screenshotSaveCheck.isSelected());
        appSettings.setExternalServerUrl(urlField.getText().trim());
        appSettings.setOllamaApiKey(apiKeyField.getText().trim());
        appSettings.setDota2Path(dota2Field.getText().trim());
        appSettings.setAutoStart(autoStartCheck.isSelected());
        appSettings.setLanguage(lang.getLang().name());
        appSettings.setGsiPort(currentPort);
        // ── Short-circuit: if nothing changed, just show notification ──────
        boolean nothingChanged = !detectAnyFieldChanged();
        if (nothingChanged) {
            log.info("Nothing changed — skipping save");
            notify(lang.get("notify.saved.short"), false);
            returnFocusToRoot();
            return;
        }

        settings.saveSettings(appSettings);
        enterApiKeySpoilerMode(); // mask API key after every save

        // If port or dota2 path changed — check running processes and warn user
        boolean portChanged = !currentPort.equals(snapshotPort);
        boolean pathChanged = !dota2Field.getText().trim().equals(snapshotDota2Path);
        if (portChanged || pathChanged) {
            String newDota2Path = dota2Field.getText().trim();
            if (pathChanged && !newDota2Path.isBlank()) {
                // Validate the manually-entered path
                Optional<String> pathErr = gsiConfig.validateDota2Path(newDota2Path);
                if (pathErr.isPresent()) {
                    notify(lang.get(pathErr.get()), true);
                    return;
                }
                // Try to inject Steam launch param for the new path
                applySteamLaunchParam(newDota2Path);
                // Warn to restart Steam if it is currently running
                checkSteamRunningForPathChange();
            }
            if (portCheckService != null && portCheckService.isDota2Running()) {
                ToastNotification.warning(lang.get("notify.dota2RestartNeeded"));
            }
        }

        // ── Save animation when app is running (skip if only lang changed) ──
        if (appService.isRunning() && detectServerConnectionChanged()) {
            startSaveAnimation();
            appService.reEnableAsync(() -> {
                stopSaveAnimation();
                syncStatus();
                // Refresh snapshot AFTER server restarts so change-detection
                // compares against the values that are NOW running, not the
                // values from the previous save. Without this, switching back
                // to the original model appears as "no change" on next Save.
                refreshSnapshot();
                if (trayManager != null) {
                    SwingUtilities.invokeLater(trayManager::updateToggleLabel);
                }
                notify(lang.get("notify.saved.short"), false);
                returnFocusToRoot();
            });
        } else {
            // Sync save: refresh snapshot immediately so next Save detects
            // a round-trip back to the pre-save values as a real change.
            refreshSnapshot();
            notify(lang.get("notify.saved.short"), false);
        }
        returnFocusToRoot();
    }

    private void handleClose() {
        log.info("Settings window closed");
        close();
    }

    private void handleOpenInstructions() {
        if (instructionWindow != null) {
            instructionWindow.show(stage);
        }
    }

    private void handleRefresh() {
        startRefreshAnim();
        modelCombo.setValue(null);
        modelCombo.setItems(FXCollections.emptyObservableList());
        modelCombo.setPromptText(lang.get("field.model.loading"));
        modelCombo.setButtonCell(modelBtnCell());

        CompletableFuture.supplyAsync(ollama::refreshWithResult)
                .thenAccept(result -> Platform.runLater(() -> {
                    if (!result.isSuccess()) {
                        stopRefreshAnim();
                        modelCombo.setPromptText(lang.get("field.model.prompt"));
                        modelCombo.setButtonCell(modelBtnCell());
                        notify(lang.get("notify.fetch.short"), true);
                    } else {
                        fillModels(result.models());
                    }
                }));
    }

    /**
     * Called when Dota 2 path field changes (via Browse or manual typing).
     * If steam.exe is running, the localconfig.vdf cannot be modified reliably
     * (Steam overwrites it on exit). Warn the user to restart Steam.
     */
    private void checkSteamRunningForPathChange() {
        if (portCheckService == null || !portCheckService.isSteamRunning()) {
            return;
        }
        ToastNotification.warning(lang.get("notify.steamRunningPatchWarning"));
    }

    private void applySteamLaunchParam(String dota2Path) {
        if (steamLaunchService == null) {
            log.warn("SteamLaunchService not wired — skipping launch param injection");
            return;
        }
        log.info("Applying Steam launch param for path: {}", dota2Path);
        SteamLaunchResult result = steamLaunchService.applyLaunchParam(dota2Path);
        if (!result.success()) {
            log.warn("Steam launch param injection failed: {}", result.errorMessage());
            showSteamManualDialog(result.errorMessage());
            return;
        }
        if (result.alreadySet()) {
            log.info("-gamestateintegration already present, nothing to do");
            return;
        }
        log.info("Steam launch param applied to: {}", result.modifiedFiles());
        ToastNotification.success(lang.get("notify.steamParamApplied"));
    }

    /**
     * Shows a modal dialog telling user to add the param manually.
     */
    private void showSteamManualDialog(String reason) {
        Platform.runLater(() -> {
            boolean steamRunning = portCheckService != null && portCheckService.isSteamRunning();
            String extra = steamRunning
                    ? "\n\n" + lang.get("dialog.steamParam.steamRunning")
                    : Strings.EMPTY;
            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.setTitle("Steam Launch Options");
            alert.setHeaderText(lang.get("dialog.steamParam.header"));
            alert.setContentText(lang.get("dialog.steamParam.body") + "\n\n" + reason + extra);
            if (stage != null && stage.isShowing()) alert.initOwner(stage);
            alert.getDialogPane().getStylesheets().add(ReadFileUtil.loadCssFile(MainWindow.class));
            alert.showAndWait();
        });
    }

    private void handleOpenCfgFile() {
        String path = dota2Field.getText().trim();
        if (path.isBlank()) return;
        File cfg = new File(
                path + File.separator + "game" + File.separator
                        + "dota" + File.separator + "cfg" + File.separator
                        + "gamestate_integration" + File.separator
                        + "gamestate_integration_d2gsia.cfg");
        log.info("Opening cfg file: {}", cfg.getAbsolutePath());
        if (!cfg.exists()) {
            notify(lang.get("notify.cfg.notfound"), true);
            return;
        }
        try {
            Desktop.getDesktop().open(cfg);
        } catch (Exception e) {
            log.error("Cannot open cfg file: {}", e.getMessage(), e);
            notify(lang.get("notify.cfg.openfail"), true);
        }
    }

    private void handleBrowse() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select 'dota 2 beta' folder");
        String cur = dota2Field.getText().trim();
        File initial = new File(
                cur.isBlank()
                        ? System.getProperty("user.home")
                        : cur
        );
        if (initial.exists()) {
            chooser.setInitialDirectory(initial);
        }

        File selected = chooser.showDialog(stage);
        if (selected != null) {
            String path = selected.getAbsolutePath();
            log.info("Dota 2 folder: {}", path);

            Optional<String> err = gsiConfig.validateDota2Path(path);
            if (err.isPresent()) {
                notify(lang.get(err.get()), true);
                return;
            }

            dota2Field.setText(path);

            // Use existing port if set, else default
            String port = !portField.getText().isBlank()
                    ? portField.getText().trim()
                    : "44444";
            GsiSetupResult result = gsiConfig.setupGsiConfig(path, port);

            if (!result.success()) {
                notify(lang.get(result.errorKey()), true);
                return;
            }

            // Unlock port field AFTER successful browse
            setPortLocked(false);
            portField.setText(result.port());
            lastSavedPort = result.port();

            // Persist
            AppSettings appSettings = settings.loadSettings();
            appSettings.setGsiPort(result.port());
            appSettings.setGsiPortLocked(true);
            settings.saveSettings(appSettings);
            appSettings.setDota2Path(path);

            notify(lang.get("notify.cfg.created"), false);
            log.info("GSI config created. Port: {}", result.port());

            // Inject -gamestateintegration Steam launch parameter
            applySteamLaunchParam(path);
        }
    }

    // ─── Save Animation ────────────────────────────────────────────────

    private void startSaveAnimation() {
        if (saveAnimRunning) {
            return;
        }
        saveBtn.setGraphic(saveSpinner);
        saveBtn.setText(Strings.EMPTY);
        cancelBtn.setDisable(true);
        saveBtn.setDisable(false); // stays clickable but shows spinner
        saveAnimRunning = true;
        syncStatus();
        log.debug("Save animation started");
    }

    private void stopSaveAnimation() {
        saveAnimRunning = false;
        saveBtn.setText(lang.get("btn.save"));
        cancelBtn.setDisable(false);
        saveBtn.setGraphic(null);
        log.debug("Save animation stopped");
    }

    // ─── Refresh Animation ─────────────────────────────────────────────

    private void startRefreshAnim() {
        if (refreshRunning) {
            return;
        }
        refreshRunning = true;
        refreshBtn.setDisable(true);
        refreshRotate.playFromStart();
    }

    private void stopRefreshAnim() {
        if (!refreshRunning) {
            return;
        }
        refreshRunning = false;
        refreshRotate.stop();
        refreshBtn.setRotate(0);
        refreshBtn.setDisable(false);
    }

    // ─── Notification — opacity only, no layout shift ─────────────────

    private void notify(String text, boolean error) {
        if (notifyPause != null) {
            notifyPause.stop();
        }
        if (notifyFade != null) {
            notifyFade.stop();
        }

        saveNotif.setText(text);
        saveNotif.setOpacity(1.0);
        saveNotif.getStyleClass().remove("save-notification-error");
        if (error) {
            saveNotif.getStyleClass().add("save-notification-error");
        }

        notifyPause = new PauseTransition(NOTIFY_PAUSE);
        notifyPause.setOnFinished(event -> {
            notifyFade = new FadeTransition(NOTIFY_FADE, saveNotif);
            notifyFade.setFromValue(1.0);
            notifyFade.setToValue(0.0);
            notifyFade.play();
        });
        notifyPause.play();
    }

    // ─── Port lock helpers ─────────────────────────────────────────────

    private void setPortLocked(boolean locked) {
        portField.setEditable(!locked);
        if (locked) {
            if (!portField.getStyleClass().contains("d2-text-field-locked")) {
                portField.getStyleClass().add("d2-text-field-locked");
            }
        } else {
            portField.getStyleClass().remove("d2-text-field-locked");
        }
    }

    // ─── Validation ───────────────────────────────────────────────────

    private boolean validateAll() {
        urlDirty = true;
        return validateUrl();
    }

    private boolean validateUrl() {
        String url = urlField.getText().trim();
        if (url.isEmpty()) {
            setUrlError(false);
            return true;
        }
        boolean valid = UrlValidator.isValid(url);
        setUrlError(!valid);
        return valid;
    }

    private void setUrlError(boolean error) {
        if (error) {
            if (!urlField.getStyleClass().contains("error")) urlField.getStyleClass().add("error");
        } else {
            urlField.getStyleClass().remove("error");
        }
        urlErrorLabel.setVisible(error);
        urlErrorLabel.setManaged(error);
    }

    // ─── Text Refresh ─────────────────────────────────────────────────

    private void refreshAllText() {
        screenshotSaveLabel.setText(lang.get("field.screenshots.label"));
        autoStartLabel.setText(lang.get("field.autoStart.label"));
        dota2Field.setPromptText(lang.get("field.dota2Path.ph"));
        apiKeyField.setPromptText(lang.get("field.apiKey.ph"));
        dota2Label.setText(lang.get("field.dota2Path.label"));
        apiKeyLabel.setText(lang.get("field.apiKey.label"));
        urlErrorLabel.setText(lang.get("field.url.error"));
        portField.setPromptText(lang.get("field.port.ph"));
        apiKeyDesc.setText(lang.get("field.apiKey.desc"));
        modelLabel.setText(lang.get("field.model.label"));
        urlField.setPromptText(lang.get("field.url.ph"));
        sectionLabel.setText(lang.get("section.config"));
        modelDesc.setText(lang.get("field.model.desc"));
        portLabel.setText(lang.get("field.port.label"));
        urlLabel.setText(lang.get("field.url.label"));
        portDesc.setText(lang.get("field.port.desc"));
        urlDesc.setText(lang.get("field.url.desc"));
        browseBtn.setText(lang.get("btn.browse"));
        cancelBtn.setText(lang.get("btn.cancel"));
        saveBtn.setText(lang.get("btn.save"));
        syncLangBtns();
        if (modelCombo.getValue() == null) {
            modelCombo.setPromptText(lang.get("field.model.prompt"));
            modelCombo.setButtonCell(modelBtnCell());
        }
        syncStatus();
    }

    // ─── Status ───────────────────────────────────────────────────────

    /**
     * Called on FX thread whenever AppService running/transitioning state changes.
     * Disables Save + tray-toggle during stop/start; re-enables when idle.
     */
    private void syncControlsWithTransition() {
        boolean busy = appService.isTransitioning();
        // Save button: spinner while busy, normal when idle
        if (busy) {
            startSaveAnimation();
        } else {
            if (saveAnimRunning) {
                stopSaveAnimation();
            }
        }
        // Cancel locked while transitioning (same as during user-Save)
        if (cancelBtn != null) {
            cancelBtn.setDisable(busy);
        }
        // Notify tray: disable/enable toggle label + toggle enabled state
        if (trayManager != null) {
            SwingUtilities.invokeLater(() -> trayManager.setToggleDisabled(busy));
        }
        syncStatus();
        log.debug("Controls sync: transitioning={}", busy);
    }

    /**
     * Updates the snapshot values to match the current persisted settings.
     * Must be called after every successful save (sync or async) so that
     * change-detection always compares against what is currently running.
     */
    private void refreshSnapshot() {
        AppSettings appSettings = settings.loadSettings();

        snapshotScreenshotSave = appSettings.isScreenshotSaveEnabled();
        snapshotUrl = appSettings.getExternalServerUrl();
        snapshotApiKey = appSettings.getOllamaApiKey();
        snapshotModel = appSettings.getSelectedModel();
        snapshotDota2Path = appSettings.getDota2Path();
        snapshotAutoStart = appSettings.isAutoStart();
        snapshotPort = appSettings.getGsiPort();
        snapshotLang = lang.getLang();
        log.debug("Snapshot refreshed after save");
    }

    public void updateStatusIndicator() {
        Platform.runLater(this::syncStatus);
    }

    private void syncStatus() {
        if (statusDot != null) {
            boolean active = appService.isRunning();
            if (active) {
                statusDot.getStyleClass().removeAll("status-dot");
                statusDot.getStyleClass().addAll("status-dot", "active");
            } else {
                statusDot.getStyleClass().removeAll("status-dot", "active");
                statusDot.getStyleClass().add("status-dot");
            }
            if (statusLabel != null) {
                statusLabel.setText(lang.get(active ? "status.active" : "status.inactive"));
            }
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────

    private TextField tf(String prompt) {
        TextField field = new TextField();
        field.getStyleClass().add("d2-text-field");
        field.setContextMenu(new ContextMenu()); // disable right-click context menu
        field.setMaxWidth(Double.MAX_VALUE);
        field.setPrefHeight(FIELD_H);
        field.setPromptText(prompt);
        field.setMinHeight(FIELD_H);
        field.setMaxHeight(FIELD_H);
        return field;
    }

    private Label lbl(String t) {
        Label label = new Label(t);
        label.getStyleClass().add("field-label");
        return label;
    }

    private Label dsc(String t) {
        Label label = new Label(t);
        label.getStyleClass().add("field-description");
        label.setWrapText(true);
        return label;
    }

    private VBox fRow(Label label, Node input, Label desc) {
        VBox v = new VBox(4, label, input, desc);
        v.setFillWidth(true);
        return v;
    }

    private Region growRegion() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }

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

    private boolean detectAnyFieldChanged() {
        boolean screenshotSaveDiff = screenshotSaveCheck.isSelected() != snapshotScreenshotSave;
        boolean apiKeyDiffers = !Objects.equals(apiKeyField.getText().trim(), snapshotApiKey);
        boolean pathDiffers = !Objects.equals(dota2Field.getText().trim(), snapshotDota2Path);
        boolean portDiffers = !Objects.equals(portField.getText().trim(), snapshotPort);
        boolean urlDiffers = !Objects.equals(urlField.getText().trim(), snapshotUrl);
        boolean autoStartDiff = autoStartCheck.isSelected() != snapshotAutoStart;
        boolean langDiffers = pendingLang != snapshotLang;
        boolean modelDiffers = !Objects.equals(
                snapshotModel,
                modelCombo.getValue() != null ? modelCombo.getValue() : Strings.EMPTY
        );
        log.debug("change detection: apiKey={} path={} port={} url={} autoStart={} lang={} model={} screenshotSaveDiff={}",
                apiKeyDiffers, pathDiffers, portDiffers, urlDiffers, autoStartDiff, langDiffers, modelDiffers, screenshotSaveDiff);
        return apiKeyDiffers || pathDiffers || portDiffers || urlDiffers || autoStartDiff || langDiffers || modelDiffers || screenshotSaveDiff;
    }

    private boolean detectServerConnectionChanged() {
        boolean screenshotSaveDiff = screenshotSaveCheck.isSelected() != snapshotScreenshotSave;
        boolean apiKeyDiffers = !Objects.equals(snapshotApiKey, apiKeyField.getText().trim());
        boolean pathDiffers = !Objects.equals(snapshotDota2Path, dota2Field.getText().trim());
        boolean portDiffers = !Objects.equals(snapshotPort, portField.getText().trim());
        boolean urlDiffers = !Objects.equals(snapshotUrl, urlField.getText().trim());
        boolean modelDiffers = !Objects.equals(
                snapshotModel,
                modelCombo.getValue() != null ? modelCombo.getValue() : Strings.EMPTY
        );
        log.debug("detectServerConnectionChanged: apiKeyDiffers={}, pathDiffers={}, portDiffers={}, urlDiffers={}, modelDiffers={}, screenshotSaveDiff={}",
                apiKeyDiffers, pathDiffers, portDiffers, urlDiffers, modelDiffers, screenshotSaveDiff);
        return apiKeyDiffers || pathDiffers || portDiffers || urlDiffers || modelDiffers || screenshotSaveDiff;
    }

    /**
     * Prevents focus jumping to first input field after save/async callbacks.
     */
    private void returnFocusToRoot() {
        if (stage != null && stage.isShowing()) {
            stage.getScene().getRoot().requestFocus();
        }
    }

    /**
     * Returns true if the node (or any ancestor) is a focusable text/combo input.
     */
    private boolean isFocusableInput(Node inputNode) {
        Node node = inputNode;
        while (node != null) {
            if (node instanceof TextInputControl || node instanceof ComboBoxBase) {
                return true;
            }
            node = node.getParent();
        }
        return false;
    }

    public void close() {
        if (stage != null) {
            stage.close();
        }
    }

    public boolean isShowing() {
        return stage != null && stage.isShowing();
    }
}