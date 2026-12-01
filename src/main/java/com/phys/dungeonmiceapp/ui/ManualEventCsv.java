package com.phys.dungeonmiceapp.ui;

import com.google.gson.*;
import com.phys.dungeonmiceapp.database.*;
import com.phys.dungeonmiceapp.model.Video;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Separate export: manual annotations never overwrite Python's automatic results. */
public final class ManualEventCsv {
    private ManualEventCsv() { }
    public static List<JsonObject> snapshot(String project, String onlyVideo) {
        List<JsonObject> rows = new ArrayList<>();
        for (Video video : VideoRepository.findByGroup(project)) if (onlyVideo == null || onlyVideo.equals(video.getId())) {
            for (JsonElement item : ManualEventRepository.events(video.getId())) {
                JsonObject value = item.getAsJsonObject(); value.addProperty("videoId", video.getId()); value.addProperty("videoName", video.getTitle()); rows.add(value);
            }
        }
        rows.sort(Comparator.comparing((JsonObject value) -> value.get("videoName").getAsString()).thenComparingDouble(value -> value.get("start").getAsDouble())); return rows;
    }
    public static void write(List<JsonObject> rows, Path destination) throws IOException {
        Path temporary = Files.createTempFile(destination.toAbsolutePath().getParent(), ".manual-events-", ".csv");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                writer.write("\ufeffevent_id,video_id,video,event,origin,kind,start_seconds,end_seconds,duration_seconds,start_frame,end_frame,time_basis,end_time_basis,status,zone,key\r\n");
                for (JsonObject event : rows) {
                    List<String> cells = new ArrayList<>();
                    for (String key : new String[]{"id", "videoId", "videoName", "name"}) cells.add(event.get(key).getAsString());
                    cells.add("manual"); cells.add(event.has("zone") ? "zone_visit" : event.get("interval").getAsBoolean() ? "interval" : "point"); cells.add(event.get("start").getAsString());
                    cells.add(event.has("end") ? event.get("end").getAsString() : ""); cells.add(event.has("end") ? Double.toString(event.get("end").getAsDouble() - event.get("start").getAsDouble()) : "");
                    for (String key : new String[]{"startFrame", "endFrame"}) cells.add(event.has(key) && event.get(key).getAsInt() > 0 ? event.get(key).getAsString() : "");
                    cells.add(event.get("basis").getAsString()); cells.add(event.has("endBasis") ? event.get("endBasis").getAsString() : ""); cells.add(ManualEventRepository.isOpen(event) ? "open" : "closed");
                    cells.add(event.has("zone") ? event.get("zone").getAsString() : ""); cells.add(event.has("key") ? event.get("key").getAsString() : "");
                    for (int i = 0; i < cells.size(); i++) { if (i > 0) writer.write(','); String value = cells.get(i); if (value.matches("^[=+@-].*")) value = "'" + value; writer.write('"'); writer.write(value.replace("\"", "\"\"")); writer.write('"'); } writer.write("\r\n");
                }
            }
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
    }
}
