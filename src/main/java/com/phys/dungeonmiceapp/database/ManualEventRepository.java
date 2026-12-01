package com.phys.dungeonmiceapp.database;

import com.google.gson.*;
import com.phys.dungeonmiceapp.session.SessionManager;
import java.util.*;

/** User annotations are scientific input, never bounded or cleared with technical logs. */
public final class ManualEventRepository {
    private ManualEventRepository() { }
    private static JsonObject owned(String collection, String id) {
        if (!SessionManager.isLoggedIn()) throw new IllegalArgumentException("Inicia sesion");
        JsonObject filter = new JsonObject(); filter.addProperty("_id", id); filter.addProperty("ownerId", SessionManager.getCurrentUser().getId());
        JsonObject document = DatabaseManager.findOne(collection, filter);
        if (document == null) throw new IllegalArgumentException("Elemento no disponible"); return document;
    }
    private static JsonArray array(JsonObject document, String field) { return document.has(field) ? document.getAsJsonArray(field).deepCopy() : new JsonArray(); }
    private static void save(JsonObject document, String field, JsonArray value) {
        JsonElement previous = document.get(field); document.add(field, value);
        try { DatabaseManager.persist(); } catch (RuntimeException ex) { if (previous == null) document.remove(field); else document.add(field, previous); throw ex; }
    }
    public static JsonArray types(String project) { return array(owned("videoGroups", project), "manualButtons"); }
    public static JsonArray events(String video) { return array(owned("videos", video), "manualEvents"); }
    public static String saveType(String project, String id, String name, boolean interval, String color) {
        return saveType(project, id, name, interval, color, null, null);
    }
    public static String saveZoneType(String project, String id, String zone, String key, String color) {
        if (zone == null || key == null) throw new IllegalArgumentException("Indica la zona y su tecla");
        zone = zone.trim(); key = key.trim().toUpperCase(Locale.ROOT);
        if (zone.isEmpty() || zone.length() > 60 || !key.matches("[A-Z0-9]")) throw new IllegalArgumentException("Indica una zona y una tecla de A a Z o de 0 a 9");
        return saveType(project, id, zone, true, color, zone, key);
    }
    private static String saveType(String project, String id, String name, boolean interval, String color, String zone, String key) {
        JsonObject document = owned("videoGroups", project); JsonArray types = types(project); name = name.trim();
        if (name.isEmpty() || name.length() > 60 || !color.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Nombre o color invalido");
        JsonObject edited = null;
        for (JsonElement item : types) {
            JsonObject type = item.getAsJsonObject();
            if (type.get("id").getAsString().equals(id)) edited = type;
            else {
                if (type.get("name").getAsString().equalsIgnoreCase(name)) throw new IllegalArgumentException("Ese boton ya existe");
                if (key != null && type.has("key") && key.equals(type.get("key").getAsString())) throw new IllegalArgumentException("Esa tecla ya esta asignada a otra zona del proyecto");
            }
        }
        if (id != null && edited == null) throw new IllegalArgumentException("Boton no disponible");
        if (edited != null && edited.get("interval").getAsBoolean() != interval && hasOpen(project, id)) throw new IllegalArgumentException("Cierra los intervalos antes de cambiar el tipo");
        if (edited != null && !Objects.equals(edited.has("zone") ? edited.get("zone").getAsString() : null, zone) && hasOpen(project, id)) throw new IllegalArgumentException("Marca la salida antes de cambiar la zona");
        if (edited == null) { if (types.size() >= 32) throw new IllegalArgumentException("Maximo 32 botones por proyecto"); edited = new JsonObject(); id = UUID.randomUUID().toString(); edited.addProperty("id", id); types.add(edited); }
        edited.addProperty("name", name); edited.addProperty("interval", interval); edited.addProperty("color", color);
        if (zone == null) { edited.remove("zone"); edited.remove("key"); } else { edited.addProperty("zone", zone); edited.addProperty("key", key); }
        save(document, "manualButtons", types); return id;
    }
    private static boolean hasOpen(String project, String type) {
        for (JsonElement value : DatabaseManager.findAll("videos")) {
            JsonObject video = value.getAsJsonObject();
            if (video.has("groupId") && video.has("ownerId") && project.equals(video.get("groupId").getAsString()) && video.get("ownerId").getAsString().equals(SessionManager.getCurrentUser().getId()))
                for (JsonElement event : array(video, "manualEvents")) if (event.getAsJsonObject().get("typeId").getAsString().equals(type) && isOpen(event.getAsJsonObject())) return true;
        }
        return false;
    }
    public static boolean isOpen(JsonObject event) { return event.get("interval").getAsBoolean() && !event.has("end"); }
    public static void deleteType(String project, String id) {
        JsonObject document = owned("videoGroups", project);
        if (hasOpen(project, id)) throw new IllegalArgumentException("Cierra los intervalos antes de eliminar el boton");
        JsonArray values = types(project); values.asList().removeIf(value -> value.getAsJsonObject().get("id").getAsString().equals(id)); save(document, "manualButtons", values);
    }
    private static void time(double seconds, int frame) { if (!Double.isFinite(seconds) || seconds < 0 || seconds > 10000000 || frame < 0) throw new IllegalArgumentException("Tiempo no disponible o invalido"); }
    public static String mark(String videoId, String typeId, double seconds, int frame, String basis) {
        time(seconds, frame);
        if (!Arrays.asList("playback", "source-frame").contains(basis)) throw new IllegalArgumentException("Reloj desconocido");
        if ("source-frame".equals(basis) && frame < 1 || "playback".equals(basis) && frame != 0) throw new IllegalArgumentException("Precision de frame incompatible con el reloj");
        JsonObject video = owned("videos", videoId); JsonObject type = null;
        for (JsonElement item : types(video.get("groupId").getAsString())) if (typeId.equals(item.getAsJsonObject().get("id").getAsString())) type = item.getAsJsonObject();
        if (type == null) throw new IllegalArgumentException("Boton no disponible");
        JsonArray events = events(videoId);
        for (JsonElement value : events) {
            JsonObject event = value.getAsJsonObject();
            if (typeId.equals(event.get("typeId").getAsString()) && isOpen(event)) {
                if (seconds < event.get("start").getAsDouble()) throw new IllegalArgumentException("El final no puede ser anterior al inicio");
                event.addProperty("end", seconds); event.addProperty("endFrame", frame); event.addProperty("endBasis", basis); save(video, "manualEvents", events); return event.get("id").getAsString();
            }
        }
        if (events.size() >= 100000) throw new IllegalArgumentException("Limite de eventos alcanzado; no se eliminaron anotaciones");
        JsonObject event = new JsonObject(); String id = UUID.randomUUID().toString();
        event.addProperty("id", id); event.addProperty("typeId", typeId); event.addProperty("name", type.get("name").getAsString());
        event.addProperty("interval", type.get("interval").getAsBoolean()); event.addProperty("start", seconds); event.addProperty("startFrame", frame);
        event.addProperty("basis", basis); event.addProperty("source", "manual"); event.addProperty("createdAt", System.currentTimeMillis());
        if (type.has("zone")) { event.addProperty("zone", type.get("zone").getAsString()); event.addProperty("key", type.get("key").getAsString()); }
        if (!type.get("interval").getAsBoolean()) { event.addProperty("end", seconds); event.addProperty("endFrame", frame); event.addProperty("endBasis", basis); }
        events.add(event); save(video, "manualEvents", events); return id;
    }
    public static void delete(String videoId, String eventId) {
        JsonObject video = owned("videos", videoId); JsonArray values = events(videoId);
        values.asList().removeIf(value -> value.getAsJsonObject().get("id").getAsString().equals(eventId)); save(video, "manualEvents", values);
    }
    public static void editTimes(String videoId, String eventId, double start, Double end) {
        time(start, 0); if (end != null) { time(end, 0); if (end < start) throw new IllegalArgumentException("El final es anterior al inicio"); }
        JsonObject video = owned("videos", videoId); JsonArray values = events(videoId);
        JsonObject edited = null; for (JsonElement item : values) if (item.getAsJsonObject().get("id").getAsString().equals(eventId)) edited = item.getAsJsonObject();
        if (edited == null) throw new IllegalArgumentException("Evento no disponible");
        if (end == null && edited.get("interval").getAsBoolean()) {
            String type = edited.get("typeId").getAsString(); boolean exists = false;
            for (JsonElement value : types(video.get("groupId").getAsString())) exists |= type.equals(value.getAsJsonObject().get("id").getAsString());
            if (!exists) throw new IllegalArgumentException("No puedes reabrir un intervalo cuyo boton fue eliminado");
            for (JsonElement value : values) if (!eventId.equals(value.getAsJsonObject().get("id").getAsString()) && type.equals(value.getAsJsonObject().get("typeId").getAsString()) && isOpen(value.getAsJsonObject()))
                throw new IllegalArgumentException("Ya hay un intervalo abierto de ese tipo");
        }
        edited.addProperty("start", start); edited.addProperty("startFrame", 0); edited.addProperty("basis", "edited");
        if (!edited.get("interval").getAsBoolean()) end = start;
        if (end == null) { edited.remove("end"); edited.remove("endFrame"); edited.remove("endBasis"); }
        else { edited.addProperty("end", end); edited.addProperty("endFrame", 0); edited.addProperty("endBasis", "edited"); }
        save(video, "manualEvents", values);
    }
}
