package com.phys.dungeonmiceapp.ui;

import com.google.gson.*;
import com.phys.dungeonmiceapp.database.*;
import com.phys.dungeonmiceapp.model.Video;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import javafx.animation.*;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.*;
import javafx.util.Duration;

/** Explicit human annotations, independent of the technical-log view and its limits. */
public final class ManualEventPane extends VBox {
    public static final class Position {
        public final Video video; public final double seconds; public final int frame; public final String basis;
        public Position(Video video, double seconds, int frame, String basis) { this.video = video; this.seconds = seconds; this.frame = frame; this.basis = basis; }
    }
    private final Stage stage; private final String project; private final Supplier<Position> position; private final Consumer<JsonObject> review;
    private final boolean recording;
    private final FlowPane buttons = new FlowPane(6, 6);
    private final ListView<JsonObject> list = new ListView<>();
    private final Label message = new Label(), clock = new Label();
    private final Timeline monitor;
    private String videoId;
    private final Map<String, ButtonBase> controls = new LinkedHashMap<>();
    private final Set<KeyCode> pressed = new HashSet<>();
    private final Set<KeyCode> handledKeys = new HashSet<>();
    private Scene shortcutScene;
    private final javafx.event.EventHandler<KeyEvent> keyPress = this::keyPressed;
    private final javafx.event.EventHandler<KeyEvent> keyRelease = event -> { pressed.remove(event.getCode()); if (handledKeys.remove(event.getCode())) event.consume(); };
    private final javafx.beans.value.ChangeListener<Boolean> focusChange = (obs, old, focused) -> { pressed.clear(); handledKeys.clear(); };

    public ManualEventPane(Stage stage, String project, Supplier<Position> position, Consumer<JsonObject> review, boolean recording) {
        this.stage = stage; this.project = project; this.position = position; this.review = review; this.recording = recording;
        setId("manual-events"); setSpacing(10); setPadding(new Insets(12)); setMinWidth(0);
        Label title = new Label("Eventos manuales"); title.getStyleClass().add("section-heading");
        Button add = new Button("+"); add.setId("manual-add-type"); add.getStyleClass().add("icon-button"); add.setTooltip(new Tooltip("Asignar tecla a una zona")); add.setAccessibleText("Asignar tecla a una zona"); add.setOnAction(event -> typeDialog(null));
        Region spacer = new Region(); HBox.setHgrow(spacer, Priority.ALWAYS); HBox header = new HBox(6, title, spacer, add);
        buttons.setId("manual-buttons"); buttons.setMinWidth(0); buttons.prefWrapLengthProperty().bind(widthProperty().subtract(24));
        list.setId("manual-event-list"); list.setMinHeight(100); list.setPrefHeight(210); list.setPlaceholder(new Label("Sin anotaciones manuales")); VBox.setVgrow(list, Priority.ALWAYS);
        list.setCellFactory(view -> new ListCell<JsonObject>() {
            @Override protected void updateItem(JsonObject event, boolean empty) {
                super.updateItem(event, empty); setText(null); setGraphic(null);
                if (!empty && event != null) {
                    Label title = new Label(event.get("name").getAsString()); title.setWrapText(true); title.maxWidthProperty().bind(list.widthProperty().subtract(36));
                    String description = describe(event); Label time = new Label(description.substring(event.get("name").getAsString().length() + 3)); time.setWrapText(true); time.maxWidthProperty().bind(list.widthProperty().subtract(36));
                    title.textFillProperty().bind(javafx.beans.binding.Bindings.when(selectedProperty()).then(Color.WHITE).otherwise(Color.web("#202020")));
                    time.textFillProperty().bind(javafx.beans.binding.Bindings.when(selectedProperty()).then(Color.WHITE).otherwise(Color.web("#686868")));
                    setGraphic(new VBox(3, title, time)); setTooltip(new Tooltip(description + "\nManual | " + event.get("basis").getAsString()));
                } else setTooltip(null);
            }
        });
        list.setOnMouseClicked(event -> { JsonObject selected = list.getSelectionModel().getSelectedItem(); if (event.getClickCount() == 2 && selected != null) review.accept(selected); });
        Button edit = new Button("Editar tiempos"), remove = new Button("Eliminar");
        edit.setId("manual-edit-event"); remove.setId("manual-delete-event");
        for (Button button : new Button[]{edit, remove}) { button.getStyleClass().add("outline"); button.setMinWidth(0); button.setMaxWidth(150); }
        edit.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull()); remove.disableProperty().bind(edit.disableProperty());
        edit.setOnAction(event -> editTime()); remove.setOnAction(event -> attempt(() -> { JsonObject selected = list.getSelectionModel().getSelectedItem(); if (selected != null && confirm("Eliminar esta anotacion manual?")) { ManualEventRepository.delete(videoId, selected.get("id").getAsString()); refresh(); } }));
        MenuButton export = new MenuButton("Exportar CSV"); export.setId("manual-export"); export.getStyleClass().add("outline"); export.setMaxWidth(200);
        MenuItem video = new MenuItem("Video actual"), all = new MenuItem("Proyecto completo"); export.getItems().addAll(video, all);
        video.setOnAction(event -> export(false)); all.setOnAction(event -> export(true));
        message.setId("manual-status"); message.setWrapText(true); message.setMaxWidth(Double.MAX_VALUE); clock.setWrapText(true); clock.getStyleClass().add("timecode");
        Label hint = new Label("Una pulsacion marca la entrada; la siguiente, la salida. Suelta la tecla entre marcas."); hint.setWrapText(true);
        getChildren().addAll(header, hint, clock, buttons, list, new HBox(6, edit, remove), export, message);
        monitor = new Timeline(new KeyFrame(Duration.millis(200), event -> tick())); monitor.setCycleCount(Timeline.INDEFINITE);
        sceneProperty().addListener((obs, old, scene) -> { if (scene == null) monitor.stop(); else { refresh(); monitor.play(); } });
        refresh();
    }
    /** Attach to the video page so shortcuts work even while Regiones is selected. */
    public void bindShortcutsTo(Node page) {
        page.sceneProperty().addListener((obs, old, scene) -> attachShortcuts(scene));
        attachShortcuts(page.getScene());
    }
    private void attachShortcuts(Scene scene) {
        if (shortcutScene != null) {
            shortcutScene.removeEventFilter(KeyEvent.KEY_PRESSED, keyPress);
            shortcutScene.removeEventFilter(KeyEvent.KEY_RELEASED, keyRelease);
            stage.focusedProperty().removeListener(focusChange);
        }
        pressed.clear(); handledKeys.clear(); shortcutScene = recording ? scene : null;
        if (shortcutScene != null) {
            shortcutScene.addEventFilter(KeyEvent.KEY_PRESSED, keyPress);
            shortcutScene.addEventFilter(KeyEvent.KEY_RELEASED, keyRelease);
            stage.focusedProperty().addListener(focusChange);
        }
    }
    private void keyPressed(KeyEvent event) {
        boolean first = pressed.add(event.getCode());
        if (!recording || !stage.isFocused() || event.isAltDown() || event.isControlDown() || event.isMetaDown() || event.isShiftDown()) return;
        Node focus = shortcutScene.getFocusOwner();
        for (Node node = focus; node != null; node = node.getParent()) if (node instanceof TextInputControl || node instanceof ComboBoxBase) return;
        for (Window window : Window.getWindows()) if (window != stage && window.isShowing() && (window instanceof PopupWindow || window instanceof Stage && ((Stage) window).getOwner() == stage)) return;
        String key = event.getCode().getName().toUpperCase(Locale.ROOT);
        if (!key.matches("[A-Z0-9]")) return;
        attempt(() -> {
            for (JsonElement value : ManualEventRepository.types(project)) {
                JsonObject type = value.getAsJsonObject();
                if (type.has("key") && key.equals(type.get("key").getAsString())) {
                    event.consume(); handledKeys.add(event.getCode()); if (first) mark(type); return;
                }
            }
        });
    }
    private void mark(JsonObject type) {
        Position captured = position.get();
        if (captured == null || captured.video == null || !recording || !Double.isFinite(captured.seconds) || captured.seconds < 0) return;
        String id = ManualEventRepository.mark(captured.video.getId(), type.get("id").getAsString(), captured.seconds, captured.frame, captured.basis);
        JsonObject saved = ManualEventRepository.events(captured.video.getId()).asList().stream().map(JsonElement::getAsJsonObject).filter(item -> id.equals(item.get("id").getAsString())).findFirst().orElseThrow();
        message.setText(type.has("zone") ? type.get("zone").getAsString() + (ManualEventRepository.isOpen(saved) ? ": entrada guardada (dentro)" : ": salida guardada (fuera)") : "Anotacion manual guardada");
        refresh(); list.getSelectionModel().select(saved); list.scrollTo(saved);
    }
    private void tick() {
        Position now = position.get(); String current = now == null || now.video == null ? null : now.video.getId();
        if (!Objects.equals(current, videoId)) { refresh(); return; }
        boolean ready = recording && now != null && Double.isFinite(now.seconds) && now.seconds >= 0;
        controls.values().forEach(control -> control.setDisable(!ready));
        clock.setText(now == null || now.video == null ? "Selecciona un video" : now.video.getTitle() + (ready ? " | " + PlaybackPane.format(Duration.seconds(now.seconds)) : ""));
        clock.setTooltip(new Tooltip(now != null && "source-frame".equals(now.basis) ? "Tiempo del frame original; frame exacto disponible" : "Tiempo de reproduccion; sin indice de frame exacto"));
    }
    public void refresh() {
        attempt(() -> {
            Position now = position.get(); videoId = now == null || now.video == null ? null : now.video.getId();
            JsonArray events = videoId == null ? new JsonArray() : ManualEventRepository.events(videoId);
            list.getItems().clear(); for (JsonElement item : events) list.getItems().add(item.getAsJsonObject());
            controls.clear(); buttons.getChildren().clear();
            for (JsonElement item : ManualEventRepository.types(project)) {
                JsonObject type = item.getAsJsonObject(); String id = type.get("id").getAsString();
                boolean open = false; for (JsonElement value : events) if (value.getAsJsonObject().get("typeId").getAsString().equals(id) && ManualEventRepository.isOpen(value.getAsJsonObject())) open = true;
                ButtonBase button = type.get("interval").getAsBoolean() ? new ToggleButton() : new Button();
                if (button instanceof ToggleButton) ((ToggleButton) button).setSelected(open);
                button.setText((type.has("key") ? "[" + type.get("key").getAsString() + "] " : "") + type.get("name").getAsString() + (type.has("zone") ? (open ? " | Dentro - marcar salida" : " | Fuera - marcar entrada") : open ? " | Finalizar" : "")); button.setId("manual-mark-" + id);
                button.getStyleClass().add(open ? "primary" : "outline"); button.setWrapText(true); button.setMinWidth(100); button.setMaxWidth(240);
                button.setGraphic(new Circle(4, Color.web(type.get("color").getAsString())));
                button.setTooltip(new Tooltip(type.get("interval").getAsBoolean() ? "Iniciar / finalizar intervalo manual" : "Marcar evento manual puntual"));
                ContextMenu menu = new ContextMenu(); MenuItem edit = new MenuItem("Editar boton"), delete = new MenuItem("Eliminar boton"); menu.getItems().addAll(edit, delete);
                edit.setOnAction(event -> typeDialog(type)); delete.setOnAction(event -> attempt(() -> { if (confirm("Eliminar el boton? Las anotaciones guardadas se conservan.")) { ManualEventRepository.deleteType(project, id); refresh(); } }));
                button.setContextMenu(menu); button.setOnAction(event -> attempt(() -> mark(type))); controls.put(id, button); buttons.getChildren().add(button);
            }
        }); tickControlsOnly();
    }
    private void tickControlsOnly() { Position now = position.get(); boolean ready = recording && now != null && now.video != null && Double.isFinite(now.seconds); controls.values().forEach(button -> button.setDisable(!ready)); }
    private void typeDialog(JsonObject existing) {
        Dialog<ButtonType> dialog = new Dialog<>(); dialog.initOwner(stage); dialog.setTitle(existing == null ? "Crear boton" : "Editar boton");
        TextField name = new TextField(existing == null ? "" : existing.get("name").getAsString()); name.setId("manual-type-name");
        ComboBox<String> kind = new ComboBox<>(); kind.getItems().setAll("Puntual", "Intervalo", "Entrada / salida de zona"); kind.getSelectionModel().select(existing == null || existing.has("zone") ? 2 : existing.get("interval").getAsBoolean() ? 1 : 0); kind.setId("manual-type-kind");
        ComboBox<String> zone = new ComboBox<>(); zone.setEditable(true); zone.setId("manual-type-zone"); zone.setMaxWidth(Double.MAX_VALUE);
        Position current = position.get(); if (current != null && current.video != null) for (com.phys.dungeonmiceapp.model.VideoRegion region : VideoRepository.findRegions(current.video.getId())) zone.getItems().add(region.getName());
        zone.getEditor().setPromptText("Selecciona una region o escribe una zona"); zone.getEditor().setText(existing != null && existing.has("zone") ? existing.get("zone").getAsString() : "");
        ComboBox<String> key = new ComboBox<>(); key.setId("manual-type-key"); key.getItems().add("Sin asignar"); for (char value = 'A'; value <= 'Z'; value++) key.getItems().add(String.valueOf(value)); for (int value = 0; value <= 9; value++) key.getItems().add(Integer.toString(value)); key.setValue(existing != null && existing.has("key") ? existing.get("key").getAsString() : "Sin asignar");
        VBox zoneFields = new VBox(10, new Label("Zona"), zone, new Label("Tecla"), key); zoneFields.visibleProperty().bind(kind.getSelectionModel().selectedIndexProperty().isEqualTo(2)); zoneFields.managedProperty().bind(zoneFields.visibleProperty());
        Label nameLabel = new Label("Nombre"); name.visibleProperty().bind(zoneFields.visibleProperty().not()); name.managedProperty().bind(name.visibleProperty()); nameLabel.visibleProperty().bind(name.visibleProperty()); nameLabel.managedProperty().bind(name.visibleProperty());
        ColorPicker color = new ColorPicker(existing == null ? Color.web("#00874b") : Color.web(existing.get("color").getAsString()));
        Label error = new Label(); error.setWrapText(true); dialog.getDialogPane().setContent(new VBox(10, new Label("Tipo"), kind, nameLabel, name, zoneFields, new Label("Color"), color, error));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.getDialogPane().lookupButton(ButtonType.OK).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            try {
                Color value = color.getValue(); String hex = String.format(Locale.ROOT, "#%02x%02x%02x", Math.round(value.getRed() * 255), Math.round(value.getGreen() * 255), Math.round(value.getBlue() * 255));
                String id = existing == null ? null : existing.get("id").getAsString();
                if (kind.getSelectionModel().getSelectedIndex() == 2) ManualEventRepository.saveZoneType(project, id, zone.getEditor().getText(), key.getValue(), hex);
                else ManualEventRepository.saveType(project, id, name.getText(), kind.getSelectionModel().getSelectedIndex() == 1, hex);
            } catch (RuntimeException ex) { error.setText(ex.getMessage()); event.consume(); }
        }); dialog.showAndWait(); refresh();
    }
    private void editTime() {
        JsonObject selected = list.getSelectionModel().getSelectedItem(); if (selected == null) return;
        String capturedVideo = videoId;
        Dialog<ButtonType> dialog = new Dialog<>(); dialog.initOwner(stage); dialog.setTitle("Editar anotacion manual");
        Spinner<Double> start = new Spinner<>(0, 10000000, selected.get("start").getAsDouble(), .1); start.setEditable(true);
        Spinner<Double> end = new Spinner<>(0, 10000000, selected.has("end") ? selected.get("end").getAsDouble() : selected.get("start").getAsDouble(), .1); end.setEditable(true);
        CheckBox finished = new CheckBox("Intervalo cerrado"); finished.setSelected(selected.has("end")); finished.setDisable(!selected.get("interval").getAsBoolean()); end.disableProperty().bind(finished.selectedProperty().not());
        Label error = new Label(); error.setWrapText(true); VBox fields = new VBox(10, new Label("Inicio (segundos del video)"), start);
        if (selected.get("interval").getAsBoolean()) fields.getChildren().addAll(finished, new Label("Final (segundos del video)"), end);
        fields.getChildren().add(error); dialog.getDialogPane().setContent(fields); dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.getDialogPane().lookupButton(ButtonType.OK).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            try { ManualEventRepository.editTimes(capturedVideo, selected.get("id").getAsString(), Double.parseDouble(start.getEditor().getText().replace(',', '.')), finished.isSelected() ? Double.parseDouble(end.getEditor().getText().replace(',', '.')) : null); }
            catch (RuntimeException ex) { error.setText(ex.getMessage()); event.consume(); }
        }); dialog.showAndWait(); refresh();
    }
    private void export(boolean projectWide) {
        attempt(() -> {
            Position now = position.get(); if (!projectWide && (now == null || now.video == null)) return;
            java.util.List<com.google.gson.JsonObject> rows = ManualEventCsv.snapshot(project, projectWide ? null : now.video.getId());
            FileChooser chooser = new FileChooser(); chooser.setTitle("Exportar eventos manuales"); chooser.setInitialFileName("eventos-manuales.csv"); chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
            java.io.File file = chooser.showSaveDialog(stage); if (file == null) return;
            Path destination = file.toPath(); if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".csv")) destination = destination.resolveSibling(file.getName() + ".csv");
            try { ManualEventCsv.write(rows, destination); message.setText("Eventos manuales exportados: " + rows.size()); } catch (java.io.IOException ex) { throw new IllegalArgumentException(ex.getMessage(), ex); }
        });
    }
    private static String describe(JsonObject event) {
        String start = PlaybackPane.format(Duration.seconds(event.get("start").getAsDouble()));
        return event.get("name").getAsString() + " | " + (event.has("zone") ? "Entrada " : "") + start + (event.get("interval").getAsBoolean() ? (event.has("zone") ? " - Salida " : " - ") + (event.has("end") ? PlaybackPane.format(Duration.seconds(event.get("end").getAsDouble())) : "Pendiente") : "") + (event.get("startFrame").getAsInt() > 0 ? " | Frame " + event.get("startFrame").getAsInt() : "");
    }
    private boolean confirm(String text) { Alert alert = new Alert(Alert.AlertType.CONFIRMATION, text, ButtonType.OK, ButtonType.CANCEL); alert.initOwner(stage); alert.setHeaderText(null); return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK; }
    private void attempt(Runnable action) { try { action.run(); } catch (RuntimeException ex) { message.setText(ex.getMessage()); } }
}
