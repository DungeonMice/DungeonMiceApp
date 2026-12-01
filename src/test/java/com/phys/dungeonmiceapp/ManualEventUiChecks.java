package com.phys.dungeonmiceapp;

import com.google.gson.*;
import com.phys.dungeonmiceapp.database.*;
import com.phys.dungeonmiceapp.session.SessionManager;
import com.phys.dungeonmiceapp.ui.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import javafx.animation.*;
import javafx.application.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.stage.*;
import javafx.util.Duration;

public final class ManualEventUiChecks extends Application {
    private static Throwable failure; private WorkspaceView view; private Stage stage; private Timeline waiting; private String project, video, interval;
    @Override public void start(Stage stage) { this.stage = stage; safe(() -> {
        Path root = Files.createTempDirectory("manual-ui-"); System.setProperty("dungeonmice.database", root.resolve("database.enc").toString()); System.setProperty("dungeonmice.storage", root.toString());
        DatabaseManager.connect(); SessionManager.setCurrentUser(UserRepository.login("admin", "admin123"));
        project = VideoGroupRepository.saveProject(null, "Campo abierto manual", "", "OpenField", "", "", "").getId();
        VideoRepository.addReferences(project, Collections.singletonList(Paths.get(getParameters().getRaw().get(0)).toFile())); video = VideoRepository.findByGroup(project).get(0).getId();
        interval = ManualEventRepository.saveType(project, null, "Inmovilidad", true, "#00874b");
        view = new WorkspaceView(stage); Scene scene = new Scene(view, 1440, 900); scene.getStylesheets().add(App.class.getResource("/styles/workspace.css").toExternalForm()); stage.setScene(scene); stage.show();
        ((TextField) view.lookup("#login-username")).setText("admin"); ((PasswordField) view.lookup("#login-password")).setText("admin123");
        for (Node node : view.lookupAll(".button")) if (node instanceof Button && "Iniciar sesi\u00f3n".equals(((Button) node).getText())) ((Button) node).fire();
        fire("nav-video"); await(() -> player() != null && player().videoReadyProperty().get(), this::record);
    }); }
    private PlaybackPane player() { Node viewport = view.lookup("#playback-viewport"); return viewport != null && viewport.getParent() instanceof PlaybackPane ? (PlaybackPane) viewport.getParent() : null; }
    private void record() {
        check(view.lookup("#open-field-status") != null && view.lookup("#python-process") == null, "Open Field alpha never offers CrossMaze analysis under another name");
        ((TabPane) view.lookup("#video-inspector")).getSelectionModel().select(2);
        Platform.runLater(() -> safe(() -> {
            for (Window window : new ArrayList<>(Window.getWindows())) if (window.isShowing() && window.getScene().getRoot() instanceof DialogPane) {
                DialogPane pane = (DialogPane) window.getScene().getRoot(); ((ComboBox<?>) pane.lookup("#manual-type-kind")).getSelectionModel().select(0); ((TextField) pane.lookup("#manual-type-name")).setText("Acicalamiento"); ((Button) pane.lookupButton(ButtonType.OK)).fire(); return;
            }
            throw new AssertionError("Manual button dialog missing");
        })); fire("manual-add-type");
        String point = ManualEventRepository.types(project).asList().stream().map(JsonElement::getAsJsonObject).filter(type -> type.get("name").getAsString().equals("Acicalamiento")).findFirst().orElseThrow().get("id").getAsString();
        await(() -> !view.lookup("#manual-mark-" + point).isDisabled(), () -> {
            fire("manual-mark-" + point); fire("manual-mark-" + point);
            check(ManualEventRepository.events(video).size() == 2, "UI saves repeated point events independently");
            fire("manual-mark-" + interval); check(ManualEventRepository.isOpen(ManualEventRepository.events(video).get(2).getAsJsonObject()), "UI interval button starts a persisted interval");
            player().seek(1.5); await(() -> player().getPlayer().getCurrentTime().toSeconds() >= 1.4, () -> {
                fire("manual-mark-" + interval); check(!ManualEventRepository.isOpen(ManualEventRepository.events(video).get(2).getAsJsonObject()), "Same UI button finishes its video-time interval");
                ManualEventRepository.editTimes(video, ManualEventRepository.events(video).get(2).getAsJsonObject().get("id").getAsString(), .5, 1.5);
                snapshot("manual-video-desktop.png");
                fire("nav-data"); ((TabPane) view.lookup("#data-tabs")).getSelectionModel().select(1);
                await(() -> view.lookup("#manual-event-list") != null, this::data);
            });
        });
    }
    @SuppressWarnings("unchecked") private void data() {
        ListView<JsonObject> list = (ListView<JsonObject>) view.lookup("#manual-event-list");
        check(list.getItems().size() == 3, "Datos shows manual annotations separately from Python reports");
        for (Node button : view.lookupAll(".toggle-button")) if (button.getId() != null && button.getId().startsWith("manual-mark")) check(button.isDisabled(), "Datos review cannot create marks without a playback clock");
        stage.setWidth(1000); stage.setHeight(740);
        PauseTransition compact = new PauseTransition(Duration.millis(300)); compact.setOnFinished(event -> safe(() -> {
            snapshot("manual-data-compact.png"); VideoRepository.saveActivity(Collections.singletonMap(video, new JsonArray())); check(ManualEventRepository.events(video).size() == 3, "Clearing logs after UI recording preserves manual events");
            list.getSelectionModel().selectLast();
            javafx.event.Event.fireEvent(list, new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED, 4, 4, 4, 4, javafx.scene.input.MouseButton.PRIMARY, 2, false, false, false, false, false, false, false, false, false, true, null));
            await(() -> player() != null && player().videoReadyProperty().get() && player().getPlayer().getCurrentTime().toSeconds() >= .45, () -> {
                check(true, "Double click in Datos reopens the original video at the manual source timestamp"); view.close();
                PauseTransition cleanup = new PauseTransition(Duration.millis(700)); cleanup.setOnFinished(done -> { stage.hide(); Platform.exit(); }); cleanup.play();
            });
        })); compact.play();
    }
    private void snapshot(String name) {
        try {
            view.applyCss(); view.layout(); javafx.scene.image.WritableImage image = view.snapshot(null, null);
            java.awt.image.BufferedImage pixels = new java.awt.image.BufferedImage((int) image.getWidth(), (int) image.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) pixels.setRGB(x, y, image.getPixelReader().getArgb(x, y));
            Path output = Paths.get("target/manual-ui"); Files.createDirectories(output); javax.imageio.ImageIO.write(pixels, "png", output.resolve(name).toFile());
        } catch (Exception ex) { throw new RuntimeException(ex); }
    }
    private void fire(String id) { ((ButtonBase) view.lookup("#" + id)).fire(); }
    private void await(BooleanSupplier condition, Runnable action) {
        if (waiting != null) waiting.stop(); int[] count = {0}; waiting = new Timeline(new KeyFrame(Duration.millis(100), event -> safe(() -> { if (condition.getAsBoolean()) { waiting.stop(); Platform.runLater(() -> safe(() -> action.run())); } else if (++count[0] > 300) throw new AssertionError("Manual UI timed out"); }))); waiting.setCycleCount(Timeline.INDEFINITE); waiting.play();
    }
    @FunctionalInterface private interface Checked { void run() throws Exception; }
    private void safe(Checked action) { try { action.run(); } catch (Throwable ex) { failure = ex; ex.printStackTrace(); Platform.exit(); } }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); System.out.println("PASS " + message); }
    @Override public void stop() { if (waiting != null) waiting.stop(); if (view != null) view.close(); }
    public static void main(String[] args) { launch(args); if (failure != null) System.exit(1); }
}
