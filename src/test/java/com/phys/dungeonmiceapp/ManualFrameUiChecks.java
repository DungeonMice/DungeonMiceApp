package com.phys.dungeonmiceapp;

import com.google.gson.*;
import com.phys.dungeonmiceapp.api.*;
import com.phys.dungeonmiceapp.database.*;
import com.phys.dungeonmiceapp.session.SessionManager;
import com.phys.dungeonmiceapp.ui.*;
import com.phys.dungeonmiceapp.model.VideoRegion;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import javafx.animation.*;
import javafx.application.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.util.Duration;

public final class ManualFrameUiChecks extends Application {
    private static Throwable failure; private WorkspaceView view; private ManagedPythonBridge bridge; private Stage stage; private Timeline waiting; private String video, type;
    @Override public void start(Stage stage) throws Exception {
        this.stage = stage; Path temporary = Files.createTempDirectory("manual-frame-ui-"); System.setProperty("dungeonmice.database", temporary.resolve("database.enc").toString()); System.setProperty("dungeonmice.storage", temporary.toString()); System.setProperty("dungeonmice.events.directory", temporary.resolve("events").toString());
        DatabaseManager.connect(); SessionManager.setCurrentUser(UserRepository.login("admin", "admin123"));
        String project = VideoGroupRepository.saveProject(null, "Manual frames", "", "MorrisPool", "", "", "").getId();
        VideoRepository.addReferences(project, Collections.singletonList(Paths.get(getParameters().getRaw().get(0)).toFile())); video = VideoRepository.findByGroup(project).get(0).getId();
        VideoRepository.saveRegions(video, Collections.singletonList(VideoRegion.morris("plataforma", "#00874b", new javafx.geometry.Point2D(160,120), 80, 0, .5, 320, 240)));
        type = ManualEventRepository.saveType(project, null, "Observacion", false, "#00874b");
        view = new WorkspaceView(stage); Scene scene = new Scene(view, 1440, 900); scene.getStylesheets().add(App.class.getResource("/styles/workspace.css").toExternalForm()); stage.setScene(scene); stage.show();
        ((TextField) view.lookup("#login-username")).setText("admin"); ((PasswordField) view.lookup("#login-password")).setText("admin123");
        for (Node node : view.lookupAll(".button")) if (node instanceof Button && "Iniciar sesi\u00f3n".equals(((Button) node).getText())) ((Button) node).fire();
        bridge = new ManagedPythonBridge(System.err::println);
        bridge.start().thenAccept(uri -> Platform.runLater(() -> safe(() -> {
            view.pythonConnected(uri.toString(), bridge.frameToken()); fire("nav-video");
            await(() -> view.lookup("#playback-viewport") != null && ((PlaybackPane) view.lookup("#playback-viewport").getParent()).videoReadyProperty().get(), () -> {
                fire("python-process"); await(() -> framePane() != null && framePane().annotationFrame() != null, this::record);
            });
        }))).exceptionally(error -> { Platform.runLater(() -> fail(error)); return null; });
    }
    private FramePlaybackPane framePane() { return (FramePlaybackPane) view.lookup("#frame-player"); }
    private void record() {
        fire("frame-pause"); ((TabPane) view.lookup("#video-inspector")).getSelectionModel().select(2);
        await(() -> !view.lookup("#manual-mark-" + type).isDisabled(), () -> {
            PythonFrameClient.Frame shown = framePane().annotationFrame(); fire("manual-mark-" + type);
            JsonObject saved = ManualEventRepository.events(video).get(0).getAsJsonObject();
            check(saved.get("startFrame").getAsInt() == shown.metadata.get("index").getAsInt(), "Manual event records the displayed frame, not a queued server frame");
            check(Double.compare(saved.get("start").getAsDouble(), shown.metadata.get("sourceTime").getAsDouble()) == 0, "Manual event uses original source time without changing Python metrics");
            check(((TabPane) view.lookup("#video-inspector")).getTabs().get(1).isDisabled(), "Manual controls do not unlock automatic log review during analysis");
            fire("frame-play"); await(() -> framePane() == null, () -> {
                check(ManualEventRepository.events(video).size() == 1, "Manual observation survives analysis completion and report generation");
                view.close(); bridge.close(); stage.hide(); Platform.exit();
            });
        });
    }
    private void fire(String id) { ((ButtonBase) view.lookup("#" + id)).fire(); }
    private void await(BooleanSupplier condition, Runnable action) {
        if (waiting != null) waiting.stop(); int[] count = {0}; waiting = new Timeline(new KeyFrame(Duration.millis(100), event -> safe(() -> { if (condition.getAsBoolean()) { waiting.stop(); Platform.runLater(() -> safe(action)); } else if (++count[0] > 500) throw new AssertionError("Manual frame UI timed out"); }))); waiting.setCycleCount(Timeline.INDEFINITE); waiting.play();
    }
    private void safe(Runnable action) { try { action.run(); } catch (Throwable ex) { fail(ex); } }
    private void fail(Throwable ex) { failure = ex; ex.printStackTrace(); Platform.exit(); }
    private static void check(boolean value, String text) { if (!value) throw new AssertionError(text); System.out.println("PASS " + text); }
    @Override public void stop() { if (waiting != null) waiting.stop(); if (view != null) view.close(); if (bridge != null) bridge.close(); }
    public static void main(String[] args) { launch(args); if (failure != null) System.exit(1); }
}
