package com.phys.dungeonmiceapp;

import com.google.gson.*;
import com.phys.dungeonmiceapp.database.*;
import com.phys.dungeonmiceapp.model.*;
import com.phys.dungeonmiceapp.session.SessionManager;
import com.phys.dungeonmiceapp.ui.*;
import java.nio.file.*;
import java.util.*;
import javafx.animation.PauseTransition;
import javafx.application.*;
import javafx.event.Event;
import javafx.geometry.Point2D;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.VBox;
import javafx.stage.*;
import javafx.util.Duration;

/** Real scene filters: held keys, text focus, navigation and persisted visits. */
public final class ManualZoneShortcutChecks extends Application {
    private static Throwable failure;
    private String project, zoneId; private Video video, second; private double seconds = 1;
    private int frame = 31; private Stage stage; private ManualEventPane pane;
    private VBox page; private TextField input; private Button focus;
    @Override public void start(Stage stage) { this.stage = stage; safe(() -> {
        Path temporary = Files.createTempDirectory("manual-zone-check-"); System.setProperty("dungeonmice.database", temporary.resolve("database.enc").toString()); DatabaseManager.connect(); SessionManager.setCurrentUser(UserRepository.login("admin", "admin123"));
        project = VideoGroupRepository.saveProject(null, "Zonas manuales", "", "OpenField", "", "", "").getId();
        Path source = temporary.resolve("original.avi"), other = temporary.resolve("second.avi"); Files.writeString(source, "fixture"); Files.writeString(other, "fixture2");
        VideoRepository.addReferences(project, Arrays.asList(source.toFile(), other.toFile())); List<Video> videos = VideoRepository.findByGroup(project); video = videos.get(0); second = videos.get(1);
        VideoRepository.saveRegions(video.getId(), Collections.singletonList(new VideoRegion("Centro", "#00874b", Arrays.asList(new Point2D(1,1),new Point2D(10,1),new Point2D(10,10)), 0, 20,20)));
        input = new TextField(); focus = new Button("Video");
        pane = new ManualEventPane(stage, project, () -> new ManualEventPane.Position(video, seconds, frame, "source-frame"), event -> {}, true);
        page = new VBox(input, focus, pane); pane.bindShortcutsTo(page); Scene scene = new Scene(page, 700, 850); stage.setScene(scene); stage.show(); stage.requestFocus();
        PauseTransition ready = new PauseTransition(Duration.millis(400)); ready.setOnFinished(event -> Platform.runLater(() -> safe(this::checks))); ready.play();
    }); }
    @SuppressWarnings("unchecked") private void checks() throws Exception {
        Platform.runLater(() -> safe(() -> {
            DialogPane dialog = Window.getWindows().stream().filter(window -> window.isShowing() && window.getScene().getRoot() instanceof DialogPane).map(window -> (DialogPane) window.getScene().getRoot()).findFirst().orElseThrow();
            check(((ComboBox<?>) dialog.lookup("#manual-type-kind")).getSelectionModel().getSelectedIndex() == 2, "New assignment defaults to zone entry/exit");
            ComboBox<String> zone = (ComboBox<String>) dialog.lookup("#manual-type-zone"); check(zone.getItems().contains("Centro"), "Zone assignment offers saved video regions"); zone.getEditor().setText("Centro");
            ((ComboBox<String>) dialog.lookup("#manual-type-key")).setValue("A"); ((Button) dialog.lookupButton(ButtonType.OK)).fire();
        }));
        ((Button) pane.lookup("#manual-add-type")).fire();
        zoneId = ManualEventRepository.types(project).get(0).getAsJsonObject().get("id").getAsString();
        stage.requestFocus();
        PauseTransition ready = new PauseTransition(Duration.millis(300)); ready.setOnFinished(event -> Platform.runLater(() -> safe(this::keyboardChecks))); ready.play();
    }
    private void keyboardChecks() throws Exception {
        expect(() -> ManualEventRepository.saveZoneType(project, null, "Otra", "a", "#00874b")); expect(() -> ManualEventRepository.saveZoneType(project, null, "Otra", "SPACE", "#00874b"));
        focus.requestFocus(); press(KeyCode.A); press(KeyCode.A);
        check(events().size() == 1 && ManualEventRepository.isOpen(events().get(0).getAsJsonObject()), "First key press marks entry; holding the key cannot mark exit");
        check(((ButtonBase) pane.lookup("#manual-mark-" + zoneId)).getText().contains("Dentro"), "Occupied zone visibly offers marking its exit");
        release(KeyCode.A); seconds = 3.5; frame = 106; press(KeyCode.A); release(KeyCode.A);
        JsonObject visit = events().get(0).getAsJsonObject(); check(visit.get("start").getAsDouble() == 1 && visit.get("end").getAsDouble() == 3.5 && visit.get("startFrame").getAsInt() == 31 && visit.get("endFrame").getAsInt() == 106, "Second press records exit with source times and frames");
        input.requestFocus(); press(KeyCode.A); release(KeyCode.A); check(events().size() == 1, "Typing in a text field never records a zone visit");
        focus.requestFocus(); Event.fireEvent(focus, new KeyEvent(KeyEvent.KEY_PRESSED,"","",KeyCode.A,false,true,false,false)); release(KeyCode.A); check(events().size() == 1, "Modified shortcuts do not record visits");
        seconds = 4; frame = 121; press(KeyCode.A); release(KeyCode.A);
        expect(() -> ManualEventRepository.saveZoneType(project, zoneId, "Renombrada", "A", "#00874b"));
        ManualEventRepository.saveZoneType(project, zoneId, "Centro", "B", "#00874b"); pane.refresh();
        press(KeyCode.A); release(KeyCode.A); check(events().size() == 2 && ManualEventRepository.isOpen(events().get(1).getAsJsonObject()), "Reassigning a key disables the old key and preserves the open visit");
        seconds = 5; frame = 151; press(KeyCode.B); release(KeyCode.B); check(!ManualEventRepository.isOpen(events().get(1).getAsJsonObject()), "New key closes the existing visit");
        DatabaseManager.connect(); check("B".equals(ManualEventRepository.types(project).get(0).getAsJsonObject().get("key").getAsString()), "Zone keys and visits survive database reload");
        Path csv = Files.createTempFile("manual-zone-export-", ".csv"); ManualEventCsv.write(ManualEventCsv.snapshot(project, null), csv); String text = Files.readString(csv); check(text.contains("zone_visit") && text.contains("Centro") && text.contains("status,zone,key"), "CSV preserves manual zone identity, entry/exit and duration");
        Video first = video; video = second; seconds = 1; frame = 31; press(KeyCode.B); release(KeyCode.B); check(events().size() == 1 && ManualEventRepository.events(first.getId()).size() == 2, "A video change keeps zone occupancy independent per video");
        seconds = Double.NaN; press(KeyCode.B); release(KeyCode.B); check(ManualEventRepository.isOpen(events().get(0).getAsJsonObject()), "Missing playback clock cannot fabricate an exit");
        seconds = 2; frame = 61;
        VBox replacement = new VBox(new Label("Otra pagina")); stage.getScene().setRoot(replacement); replacement.setFocusTraversable(true); replacement.requestFocus(); Event.fireEvent(replacement, new KeyEvent(KeyEvent.KEY_PRESSED,"","",KeyCode.B,false,false,false,false));
        check(ManualEventRepository.isOpen(events().get(0).getAsJsonObject()), "Navigating away detaches manual shortcut filters");
        stage.hide(); Platform.exit();
    }
    private JsonArray events() { return ManualEventRepository.events(video.getId()); }
    private void press(KeyCode code) { Event.fireEvent(stage.getScene().getFocusOwner(), new KeyEvent(KeyEvent.KEY_PRESSED,"","",code,false,false,false,false)); }
    private void release(KeyCode code) { Event.fireEvent(stage.getScene().getFocusOwner(), new KeyEvent(KeyEvent.KEY_RELEASED,"","",code,false,false,false,false)); }
    private static void check(boolean condition, String text) { if (!condition) throw new AssertionError(text); System.out.println("PASS " + text); }
    private static void expect(Runnable action) { try { action.run(); } catch (IllegalArgumentException expected) { return; } throw new AssertionError("Invalid zone assignment accepted"); }
    @FunctionalInterface private interface Checked { void run() throws Exception; }
    private void safe(Checked action) { try { action.run(); } catch (Throwable error) { failure = error; error.printStackTrace(); Platform.exit(); } }
    public static void main(String[] args) { launch(args); if (failure != null) System.exit(1); }
}
