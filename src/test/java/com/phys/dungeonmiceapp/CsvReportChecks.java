package com.phys.dungeonmiceapp;

import com.google.gson.*;
import com.phys.dungeonmiceapp.api.*;
import com.phys.dungeonmiceapp.model.Video;
import com.phys.dungeonmiceapp.ui.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

/** Import a real delimited file through Python, then review/export without Python. */
public final class CsvReportChecks {
    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args[0]).toAbsolutePath(); Files.createDirectories(root);
        System.setProperty("dungeonmice.events.directory", root.resolve("events").toString());
        Path source = root.resolve("original.csv");
        String value = "\ufeffRegi\u00f3n;Entradas;Tiempo (s)\r\n\"Regi\u00f3n A\";3;\"1,75\"\r\n\"Regi\u00f3n; B\";2;\"linea1\nlinea2\"\r\n";
        Files.writeString(source, value); byte[] before = Files.readAllBytes(source);
        Video video = new Video("csv-video", "CSV de Python", "missing-original.avi", "project", "report-owner", new Date());
        ManagedPythonBridge bridge = new ManagedPythonBridge(System.err::println);
        try {
            PythonFrameClient client = new PythonFrameClient(bridge.start().get(30, TimeUnit.SECONDS), bridge.frameToken());
            AnalysisReports.importReport(video, client.previewReport(source));
            Path invalid = root.resolve("invalid.txt"); Files.writeString(invalid, "not a report");
            try { client.previewReport(invalid); throw new AssertionError("Invalid extension accepted"); }
            catch (java.io.IOException expected) { check(expected.getMessage().contains("422"), "Unsupported report files rejected"); }
        } finally { bridge.close(); }
        AnalysisReports.Report report = AnalysisReports.find(video).get(0);
        JsonArray rows = report.metadata.getAsJsonArray("sheets").get(0).getAsJsonObject().getAsJsonArray("rows");
        check(rows.get(1).getAsJsonArray().get(2).getAsString().equals("1,75") && rows.get(2).getAsJsonArray().get(0).getAsString().equals("Regi\u00f3n; B"), "CSV preview preserves quoted delimiters and decimal commas");
        check(rows.get(2).getAsJsonArray().get(2).getAsString().equals("linea1\nlinea2"), "CSV preview preserves quoted multiline fields");
        check(Arrays.equals(before, Files.readAllBytes(report.workbook())) && Arrays.equals(before, Files.readAllBytes(source)), "CSV import keeps original bytes and does not modify source");
        Video other = new Video("csv-video", "other", "unused", "project", "other-owner", new Date());
        check(AnalysisReports.find(other).isEmpty(), "Imported reports are isolated by user");
        Path pdf = root.resolve("csv-report.pdf"); ReportPdf.write(report, pdf);
        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            check(new PDFTextStripper().getText(document).contains("1,75"), "CSV PDF contains the imported values");
            javax.imageio.ImageIO.write(new PDFRenderer(document).renderImageWithDPI(0, 110), "png", root.resolve("csv-pdf-preview.png").toFile());
        }
    }
    private static void check(boolean value, String text) { if (!value) throw new AssertionError(text); System.out.println("PASS " + text); }
}
