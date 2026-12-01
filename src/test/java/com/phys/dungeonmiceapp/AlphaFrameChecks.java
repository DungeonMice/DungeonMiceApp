package com.phys.dungeonmiceapp;

import com.google.gson.*;
import com.phys.dungeonmiceapp.api.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;

/** Real fractional-FPS video: manual source timestamps and unchanged native metrics. */
public final class AlphaFrameChecks {
    public static void main(String[] args) throws Exception {
        Path source = Paths.get(args[0]).toAbsolutePath();
        JsonArray regions = new JsonArray(); JsonObject region = new JsonObject(); region.addProperty("id", "plataforma"); region.addProperty("type", "CircularFractionRegion");
        JsonArray center = new JsonArray(); center.add(160); center.add(120); region.add("center", center); region.addProperty("radius", 80); region.addProperty("angle_start", 0); region.addProperty("fraction", .25); region.addProperty("overlap_threshold", .5); regions.add(region);
        ManagedPythonBridge bridge = new ManagedPythonBridge(System.err::println);
        try {
            java.net.URI uri = bridge.start().get(30, TimeUnit.SECONDS);
            try (PythonFrameClient blocked = new PythonFrameClient(uri, bridge.frameToken())) {
                try { blocked.open(source, regions, "OpenField"); throw new AssertionError("Open Field was silently analyzed as another experiment"); }
                catch (java.io.IOException expected) { check(expected.getMessage().contains("Campo abierto"), "Explicit Open Field request is rejected rather than misclassified"); }
            }
            try (PythonFrameClient client = new PythonFrameClient(uri, bridge.frameToken())) {
                JsonObject info = client.open(source, regions, "MorrisPool"); double fps = info.get("sourceFps").getAsDouble();
                check(Math.abs(fps - Math.rint(fps)) > .001, "Real test video exposes fractional source FPS");
                PythonFrameClient.Frame frame, last = null; int index = 0; double previous = -1;
                while ((frame = client.frame(-1)) != null) {
                    double timestamp = frame.metadata.get("sourceTime").getAsDouble();
                    if (timestamp < previous || frame.metadata.get("index").getAsInt() != ++index) throw new AssertionError("Source clock/order regressed");
                    if (Math.abs(frame.metadata.get("time").getAsDouble() - index / info.get("fps").getAsDouble()) > 1e-8) throw new AssertionError("Native Python time was changed");
                    if (index == 1) check(Math.abs(timestamp) < .01, "Source video starts at zero while native analysis remains one-based");
                    previous = timestamp; last = frame;
                }
                check(index == info.get("total").getAsInt(), "All original frames are still analyzed");
                check(Math.abs(last.metadata.get("time").getAsDouble() - last.metadata.get("sourceTime").getAsDouble()) > .05, "Manual source clock is independent of the rounded native analysis clock");
            }
        } finally { bridge.close(); }
    }
    private static void check(boolean value, String text) { if (!value) throw new AssertionError(text); System.out.println("PASS " + text); }
}
