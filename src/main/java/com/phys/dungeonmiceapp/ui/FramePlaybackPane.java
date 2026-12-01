package com.phys.dungeonmiceapp.ui;

import com.google.gson.*;
import com.phys.dungeonmiceapp.api.PythonFrameClient;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.*;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/** Demand-paced playback. At most one frame request/image decode is in flight. */
public final class FramePlaybackPane extends VBox implements AutoCloseable {
    private final PythonFrameClient client;
    private final Consumer<ActivityLog.Entry> log;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> { Thread thread = new Thread(r, "dungeonmice-frames"); thread.setDaemon(true); return thread; });
    private final ImageView image = new ImageView();
    private final Label status = new Label("Conectando analisis por frames...");
    private final Label clock = new Label();
    private final Slider timeline = new Slider();
    private final LoadingAnimation loading = new LoadingAnimation(72);
    private final HBox controls = new HBox(6);
    private final StackPane viewport = new StackPane(image, loading, status);
    private final TabPane viewTabs = new TabPane();
    private Map<String, Image> currentViews = Collections.emptyMap();
    private final javafx.beans.property.DoubleProperty progress = new javafx.beans.property.SimpleDoubleProperty(-1);
    private final javafx.beans.property.StringProperty message = new javafx.beans.property.SimpleStringProperty("Preparando analisis...");
    private volatile boolean closed;
    private boolean playing, pending, ready, pauseLogPending;
    private int shown, processed, firstCached = 1, total;
    private double fps = 30, zoom = 1;
    private double seconds;
    private double mouseX, mouseY;
    private JsonObject previousStates;
    private Future<?> request;
    private Consumer<Throwable> onFinished = error -> { };
    private boolean finished;
    private CompletableFuture<Void> cleanup;
    private volatile EventFrameArchive archive;
    private PythonFrameClient.Frame currentFrame;

    public void setOnFinished(Consumer<Throwable> callback) { onFinished = Objects.requireNonNull(callback); }
    private void finish(Throwable error) { if (!finished) { finished = true; onFinished.accept(error); } }

    public FramePlaybackPane(PythonFrameClient client, Path source, JsonArray regions, Consumer<ActivityLog.Entry> log) {
        this(client, source, regions, log, null, null);
    }
    public FramePlaybackPane(PythonFrameClient client, Path source, JsonArray regions, Consumer<ActivityLog.Entry> log, String ownerId, String videoId) {
        this.client = client; this.log = log;
        setId("frame-player"); setSpacing(8); setMinSize(0, 0); setPadding(new Insets(12, 16, 16, 16));
        image.setPreserveRatio(true); image.setSmooth(true); image.setMouseTransparent(true); image.setId("analysis-frame");
        image.fitWidthProperty().bind(viewport.widthProperty().subtract(2)); image.fitHeightProperty().bind(viewport.heightProperty().subtract(2));
        viewport.getStyleClass().add("playback-viewport"); viewport.setMinSize(0, 180); VBox.setVgrow(viewport, Priority.ALWAYS);
        Rectangle clip = new Rectangle(); clip.widthProperty().bind(viewport.widthProperty()); clip.heightProperty().bind(viewport.heightProperty()); clip.setArcWidth(16); clip.setArcHeight(16); viewport.setClip(clip);
        loading.setId("frame-loading"); StackPane.setAlignment(loading, Pos.BOTTOM_RIGHT); StackPane.setMargin(loading, new Insets(10));
        status.getStyleClass().add("playback-status"); status.setWrapText(true); status.setMaxWidth(400); status.setId("frame-status");
        viewport.setOnScroll(event -> { setZoom(zoom * (event.getDeltaY() > 0 ? 1.12 : 1 / 1.12)); event.consume(); });
        viewport.setOnMousePressed(event -> { mouseX = event.getSceneX(); mouseY = event.getSceneY(); });
        viewport.setOnMouseDragged(event -> {
            if (zoom <= 1) return;
            image.setTranslateX(image.getTranslateX() + event.getSceneX() - mouseX); image.setTranslateY(image.getTranslateY() + event.getSceneY() - mouseY);
            mouseX = event.getSceneX(); mouseY = event.getSceneY(); clampPan();
        });
        timeline.setId("frame-seek"); timeline.setDisable(true); timeline.setMin(1);
        timeline.setOnMouseReleased(event -> seek((int) Math.round(timeline.getValue()))); timeline.setOnKeyReleased(event -> seek((int) Math.round(timeline.getValue())));
        controls.setAlignment(Pos.CENTER_LEFT); controls.getStyleClass().add("playback-toolbar"); controls.setDisable(true);
        controls.getChildren().addAll(button("|\u25c0", "frame-first", "Primer frame disponible", () -> seek(firstCached)),
            button("\u25c0", "frame-previous", "Frame anterior", () -> seek(shown - 1)),
            button("\u25b6", "frame-play", "Reproducir analisis", this::play),
            button("\u2161", "frame-pause", "Pausar analisis", this::pause),
            button("\u25b6|", "frame-next", "Frame siguiente", this::next));
        viewTabs.setId("frame-views"); viewTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE); viewTabs.getStyleClass().add("inspector-tabs");
        String[] keys = {"video", "detection", "trajectory"}, titles = {"Video", "Deteccion", "Trayectoria"};
        for (int i = 0; i < keys.length; i++) { Tab tab = new Tab(titles[i]); tab.setId("frame-view-" + keys[i]); tab.setUserData(keys[i]); viewTabs.getTabs().add(tab); }
        viewTabs.setMinHeight(44); viewTabs.setPrefHeight(44); viewTabs.setMaxHeight(44);
        viewTabs.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> {
            if (selected != null) { image.setImage(currentViews.get(selected.getUserData().toString())); setZoom(1); }
        });
        ProgressBar analysisProgress = new ProgressBar(); analysisProgress.setId("frame-progress"); analysisProgress.getStyleClass().add("frame-analysis-progress"); analysisProgress.setMaxWidth(Double.MAX_VALUE);
        analysisProgress.setMinHeight(10); analysisProgress.setPrefHeight(10); analysisProgress.setMaxHeight(10); analysisProgress.progressProperty().bind(progress);
        Label analysisMessage = new Label(); analysisMessage.setId("frame-progress-label"); analysisMessage.setWrapText(true); analysisMessage.setMaxWidth(Double.MAX_VALUE); analysisMessage.textProperty().bind(message);
        VBox analysis = new VBox(4, analysisProgress, analysisMessage); analysis.setMinHeight(VBox.USE_PREF_SIZE);
        clock.setId("frame-clock"); clock.getStyleClass().add("timecode"); getChildren().addAll(viewTabs, viewport, analysis, clock, timeline, controls);
        request = worker.submit(() -> {
            try {
                if (ownerId != null) archive = new EventFrameArchive(ownerId, videoId, source, regions);
                JsonObject info = client.open(source, regions);
                int count = info.get("total").getAsInt(); double rate = info.get("fps").getAsDouble();
                if (count <= 0 || !Double.isFinite(rate) || rate <= 0) throw new IllegalArgumentException("Metadatos de video invalidos");
                Platform.runLater(() -> { if (closed) return; total = count; fps = rate; ready = true; progress.set(0); updateMessage("Preparando"); controls.setDisable(false); status.setVisible(false); log("Analisis por frames conectado"); next(); });
            } catch (Exception error) { failed(error); }
        });
    }
    public void play() { if (closed) return; playing = true; pauseLogPending = false; if (ready && !finished) updateMessage("Procesando"); if (ready && !pending) next(); }
    public void pause() {
        boolean wasPlaying = playing; playing = false; if (ready && !finished) updateMessage("Pausado");
        if (wasPlaying && shown > 0) { if (pending) pauseLogPending = true; else log("Analisis pausado"); }
    }
    private void log(String text) {
        PythonFrameClient.Frame snapshot = currentFrame;
        if (archive == null || snapshot == null || finished) { log.accept(new ActivityLog.Entry(seconds, shown, text, text.startsWith("Error"))); return; }
        worker.submit(() -> {
            try {
                ActivityLog.Entry entry = archive.mark(snapshot, text, text.startsWith("Error"));
                Platform.runLater(() -> { if (!closed) log.accept(entry); });
            } catch (Exception error) { failed(error); }
        });
    }
    public boolean reviewFrame(int index) {
        pause(); if (!ready || pending || closed || index < firstCached || index > processed) return false;
        seek(index); return true;
    }
    public PythonFrameClient.Frame annotationFrame() { return closed ? null : currentFrame; }
    private void updateMessage(String state) {
        message.set(state + (total > 0 ? " - " + processed + "/" + total + " frames (" + (int) Math.round(Math.max(0, progress.get()) * 100) + "%)" : ""));
    }
    public void next() { if (!ready || pending || closed) return; fetch(shown < processed ? shown + 1 : -1); }
    public void seek(int index) {
        pause(); if (!ready || pending || closed || index == shown) return;
        if (index < firstCached || index > processed) { log("Frame fuera de la ventana de cache: " + firstCached + "-" + processed); timeline.setValue(shown); return; }
        fetch(index);
    }
    private void fetch(int index) {
        long started = System.nanoTime();
        pending = true; loading.setVisible(true);
        request = worker.submit(() -> {
            try {
                PythonFrameClient.Frame frame = client.frame(index);
                List<ActivityLog.Entry> saved = new ArrayList<>();
                if (archive != null) {
                    if (frame != null && index < 0) saved.addAll(archive.capture(frame));
                    else if (frame == null) {
                        if (processed != total) throw new java.io.IOException("El analisis termino antes del ultimo frame");
                        Platform.runLater(() -> { if (!closed) message.set("Generando reportes..."); });
                        archive.saveReports(client.reports());
                        if (currentFrame != null) saved.add(archive.mark(currentFrame, "Analisis por frames completado: " + processed + " frames", false));
                        saved.add(new ActivityLog.Entry(seconds, shown, "Reportes Excel y PDF disponibles en Datos", false));
                        archive.finish("completed");
                    }
                }
                Map<String, Image> decoded = new LinkedHashMap<>();
                if (frame != null) for (Map.Entry<String, byte[]> entry : frame.views.entrySet()) {
                    Image view = new Image(new ByteArrayInputStream(entry.getValue())); if (view.isError()) throw new IllegalArgumentException("Imagen recibida invalida"); decoded.put(entry.getKey(), view);
                }
                Platform.runLater(() -> {
                    if (closed) return;
                    pending = false; loading.setVisible(false);
                    saved.forEach(log);
                    if (frame == null) { playing = false; progress.set(1); updateMessage("Completado"); status.setText("Analisis completado"); status.setVisible(true); if (archive == null) log("Analisis por frames completado: " + processed + " frames"); finish(null); return; }
                    currentFrame = frame;
                    shown = frame.metadata.get("index").getAsInt();
                    seconds = frame.metadata.get("time").getAsDouble();
                    processed = Math.max(processed, shown);
                    progress.set(Math.min(1, (double) processed / total));
                    if (!finished) updateMessage(playing ? "Procesando" : "Pausado");
                    // Server exposes its exact byte/count-limited cache floor in each packet.
                    firstCached = frame.metadata.has("firstCached") ? frame.metadata.get("firstCached").getAsInt() : Math.max(1, processed - 119);
                    currentViews = decoded;
                    for (Tab tab : viewTabs.getTabs()) tab.setDisable(!decoded.containsKey(tab.getUserData().toString()));
                    if (!decoded.containsKey(viewTabs.getSelectionModel().getSelectedItem().getUserData().toString())) viewTabs.getSelectionModel().select(0);
                    image.setImage(decoded.get(viewTabs.getSelectionModel().getSelectedItem().getUserData().toString())); status.setVisible(false); timeline.setDisable(false); timeline.setMin(firstCached); timeline.setMax(Math.max(firstCached, processed)); timeline.setValue(shown);
                    clock.setText(PlaybackPane.format(Duration.seconds(frame.metadata.get("time").getAsDouble())) + "  |  Frame " + shown + "/" + total + "  |  Cache " + firstCached + "-" + processed
                            + (frame.metadata.get("recordingActive").getAsBoolean() ? "" : "  |  Calentamiento"));
                    JsonObject states = frame.metadata.getAsJsonObject("regions");
                    if (index < 0 && archive == null) {
                        for (String name : states.keySet()) {
                            boolean inside = states.getAsJsonObject(name).get("inside").getAsBoolean();
                            if (previousStates != null && previousStates.has(name) && previousStates.getAsJsonObject(name).get("inside").getAsBoolean() != inside) log(name + ": " + (inside ? "entrada" : "salida"));
                        } previousStates = states.deepCopy();
                    }
                    if (pauseLogPending && !playing) { pauseLogPending = false; log("Analisis pausado"); }
                    if (playing) {
                        long delay = Math.max(0, (long) (1000 / fps) - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
                        request = worker.schedule(() -> Platform.runLater(() -> { if (!closed && playing) next(); }), delay, TimeUnit.MILLISECONDS);
                    }
                });
            } catch (Exception error) { failed(error); }
        });
    }
    private void failed(Exception error) {
        if (closed) return;
        if (archive != null) try { archive.finish("failed"); } catch (java.io.IOException storageError) { error.addSuppressed(storageError); }
        Platform.runLater(() -> { if (closed) return; pending = false; playing = false; if (progress.get() < 0) progress.set(0); message.set("Error de analisis: " + error.getMessage()); loading.setVisible(false); status.setText(error.getMessage()); status.setVisible(true); log.accept(new ActivityLog.Entry(seconds, shown, "Error de analisis por frames: " + error.getMessage(), true)); finish(error); });
    }
    private static Button button(String text, String id, String tooltip, Runnable action) {
        Button button = new Button(text); button.setId(id); button.getStyleClass().add("icon-button"); button.setTooltip(new Tooltip(tooltip)); button.setAccessibleText(tooltip); button.setOnAction(event -> action.run()); return button;
    }
    public javafx.beans.property.ReadOnlyDoubleProperty progressProperty() { return progress; }
    public javafx.beans.property.ReadOnlyStringProperty messageProperty() { return message; }
    public void setZoom(double value) {
        zoom = Math.max(1, Math.min(5, value)); image.setScaleX(zoom); image.setScaleY(zoom);
        if (zoom == 1) { image.setTranslateX(0); image.setTranslateY(0); } else clampPan();
    }
    private void clampPan() {
        double x = Math.max(0, (image.getBoundsInLocal().getWidth() * zoom - viewport.getWidth()) / 2);
        double y = Math.max(0, (image.getBoundsInLocal().getHeight() * zoom - viewport.getHeight()) / 2);
        image.setTranslateX(Math.max(-x, Math.min(x, image.getTranslateX()))); image.setTranslateY(Math.max(-y, Math.min(y, image.getTranslateY())));
    }
    public CompletableFuture<Void> closeAsync() {
        if (cleanup != null) return cleanup;
        cleanup = new CompletableFuture<>(); closed = true; playing = false;
        if (request != null) request.cancel(true); worker.shutdownNow(); image.setImage(null); currentViews = Collections.emptyMap(); currentFrame = null;
        // Wait for an in-flight open/next before deleting the server's single session.
        Thread thread = new Thread(() -> {
            try {
                if (!worker.awaitTermination(35, TimeUnit.SECONDS)) throw new TimeoutException("No se pudo detener el analizador");
                try { if (archive != null) archive.finish("cancelled"); }
                finally { client.closeChecked(); }
                cleanup.complete(null);
            } catch (Exception error) { cleanup.completeExceptionally(error); }
        }, "dungeonmice-frame-close"); thread.setDaemon(true); thread.start();
        return cleanup;
    }
    @Override public void close() { closeAsync(); }
}
