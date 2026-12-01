package com.phys.dungeonmiceapp;

import com.google.gson.*;
import com.phys.dungeonmiceapp.database.*;
import com.phys.dungeonmiceapp.model.*;
import com.phys.dungeonmiceapp.session.SessionManager;
import com.phys.dungeonmiceapp.ui.ManualEventCsv;
import java.nio.file.*;
import java.util.*;

public final class ManualEventChecks {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("manual-check-"); System.setProperty("dungeonmice.database", root.resolve("database.enc").toString());
        DatabaseManager.connect(); User owner = UserRepository.register("manual-owner", "secret", "user", "", "", ""); SessionManager.setCurrentUser(owner);
        String project = VideoGroupRepository.saveProject(null, "Manual alpha", "", "OpenField", "", "", "").getId();
        Path source = root.resolve("original.avi"); Files.writeString(source, "unchanged video fixture");
        VideoRepository.addReferences(project, Collections.singletonList(source.toFile())); String video = VideoRepository.findByGroup(project).get(0).getId();
        String point = ManualEventRepository.saveType(project, null, "Acicalamiento", false, "#00874b");
        String interval = ManualEventRepository.saveType(project, null, "Inmovilidad", true, "#bd1738");
        expect(() -> ManualEventRepository.saveType(project, null, "acicalamiento", false, "#00874b"));
        expect(() -> ManualEventRepository.mark(video, point, 1, 0, "source-frame"));
        expect(() -> ManualEventRepository.mark(video, point, 1, 30, "playback"));
        String first = ManualEventRepository.mark(video, point, 1.25, 39, "source-frame");
        String second = ManualEventRepository.mark(video, point, 1.25, 39, "source-frame");
        check(!first.equals(second) && ManualEventRepository.events(video).size() == 2, "Repeated manual points on the same frame are retained with unique IDs");
        String span = ManualEventRepository.mark(video, interval, 2, 61, "source-frame");
        expect(() -> ManualEventRepository.deleteType(project, interval));
        expect(() -> ManualEventRepository.saveType(project, interval, "Inmovilidad", false, "#bd1738"));
        expect(() -> ManualEventRepository.mark(video, interval, 1, 0, "playback"));
        check(ManualEventRepository.mark(video, interval, 4.5, 0, "playback").equals(span), "Interval finish updates the existing annotation using video time, not wall time");
        JsonObject saved = ManualEventRepository.events(video).get(2).getAsJsonObject();
        check(saved.get("end").getAsDouble() - saved.get("start").getAsDouble() == 2.5 && saved.get("endFrame").getAsInt() == 0, "Playback does not fabricate an exact frame index");
        ManualEventRepository.editTimes(video, span, 2.5, 4.75); saved = ManualEventRepository.events(video).get(2).getAsJsonObject();
        check(saved.get("startFrame").getAsInt() == 0 && "edited".equals(saved.get("basis").getAsString()), "Editing times invalidates prior frame precision");
        String open = ManualEventRepository.mark(video, interval, 5, 0, "playback");
        expect(() -> ManualEventRepository.editTimes(video, span, 2.5, null));
        ManualEventRepository.mark(video, interval, 6, 0, "playback"); ManualEventRepository.delete(video, open);
        check(ManualEventRepository.events(video).size() == 3, "Editing cannot create competing open intervals of the same type");
        ManualEventRepository.saveType(project, point, "Nuevo nombre", false, "#00874b");
        check(ManualEventRepository.events(video).get(0).getAsJsonObject().get("name").getAsString().equals("Acicalamiento"), "Renaming buttons does not rewrite historical annotation labels");
        DatabaseManager.connect(); SessionManager.setCurrentUser(owner);
        check(ManualEventRepository.events(video).size() == 3 && ManualEventRepository.types(project).size() == 2, "Buttons and annotations survive encrypted database reload");
        VideoRepository.saveActivity(Collections.singletonMap(video, new JsonArray()));
        check(ManualEventRepository.events(video).size() == 3, "Clearing technical logs does not clear manual events");
        JsonObject filter = new JsonObject(); filter.addProperty("_id", video); JsonObject document = DatabaseManager.findOne("videos", filter);
        JsonArray many = ManualEventRepository.events(video); JsonObject seed = many.get(0).getAsJsonObject();
        for (int i = 3; i < 2100; i++) { JsonObject copy = seed.deepCopy(); copy.addProperty("id", UUID.randomUUID().toString()); many.add(copy); }
        document.add("manualEvents", many); DatabaseManager.persist();
        ManualEventRepository.mark(video, point, 6, 0, "playback");
        check(ManualEventRepository.events(video).size() == 2101 && first.equals(ManualEventRepository.events(video).get(0).getAsJsonObject().get("id").getAsString()), "Manual data is not silently truncated by the 2000-log limit");
        Path csv = root.resolve("manual.csv"); ManualEventCsv.write(ManualEventCsv.snapshot(project, null), csv);
        check(Files.readString(csv).contains("source-frame") && Files.readString(csv).contains("Acicalamiento"), "Manual export contains source, video timing and historical labels separately from Python results");
        ManualEventRepository.deleteType(project, point); check(ManualEventRepository.events(video).size() == 2101, "Deleting an unused button preserves its annotations");
        User other = UserRepository.register("manual-other", "secret", "user", "", "", ""); SessionManager.setCurrentUser(other);
        expect(() -> ManualEventRepository.events(video)); expect(() -> ManualEventRepository.types(project)); expect(() -> ManualEventRepository.delete(video, first));
        check(true, "Manual annotations and button configuration enforce user ownership");
        SessionManager.setCurrentUser(owner);
        check(ExperimentType.OPEN_FIELD.supports(new VideoRegion("test", "#00874b", Arrays.asList(new javafx.geometry.Point2D(1,1), new javafx.geometry.Point2D(4,1), new javafx.geometry.Point2D(4,4)), 0, 20, 20)), "Open Field can prepare polygon regions without claiming automatic support");
        expect(() -> ExperimentType.OPEN_FIELD.validateRegions(new JsonArray()));
        check(Files.readString(source).equals("unchanged video fixture"), "Manual workflows leave original video bytes unchanged");
        System.out.println("Disposable manual test data: " + root);
    }
    private static void expect(Runnable action) { try { action.run(); } catch (IllegalArgumentException expected) { return; } throw new AssertionError("Invalid or unauthorized operation accepted"); }
    private static void check(boolean value, String text) { if (!value) throw new AssertionError(text); System.out.println("PASS " + text); }
}
