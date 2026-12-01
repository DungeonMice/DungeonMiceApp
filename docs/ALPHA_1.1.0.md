# Dungeon Mice 1.1.0-alpha.1

Development branch: `realeses`, based on `flag` 1.0.9. This is not a
production release. Numeric installer versions use `1.1.0`; publish any alpha
artifacts under `v1.1.0-alpha.1` with the GitHub Pre-release flag. The Java title
bar explicitly identifies the alpha. Stable `flag` is not modified.

## Manual Events

The default new assignment is Entrada / salida de zona. Choose an existing video
region name or enter a manual zone name, then assign an unmodified letter A-Z or
digit 0-9. One press records entry; release and press again to record exit. Each
visit retains both source times, available frame indices and its duration. The
button shows Dentro/Fuera and offers the next action. Several zones may be open
independently. The initial state is outside; no prior entry is invented.

Keys are project-specific, unique and persistent. They work on the Video page,
including with Regiones selected, and follow the active video in a frame batch.
Holding a key does not repeat marks. Text editing, open popups/dialogs, modified
key combinations, missing clocks and other pages do not record visits. Navigation
detaches the filters. Existing generic point/interval annotations are preserved.
Changing a zone requires closing its visits first; reassigning its key does not.
Manual CSV adds zone/key columns and uses zone_visit for these visits. Named
zones are human observation labels; selecting a saved region does not change its
geometry or enable automatic Python tracking.

In Video, the Manuales inspector tab has project-specific custom buttons. Use
the plus control to create a named point or interval button with a color. The
button context menu edits/removes definitions. Renaming/removing definitions
does not rewrite existing annotations. A definition with an open interval cannot
be deleted or switched to point mode until that interval is closed or removed.

Point buttons save every explicit click, including repeated clicks on the same
frame. Interval buttons toggle start/end using video time, not elapsed wall time.
An interrupted or abandoned interval remains saved as open; no end is invented.
Intervals of different types may overlap. Each annotation has a unique ID, an
immutable label snapshot, its source (`manual`), time basis and available frames.
Editing times clears any old exact-frame claim. Delete/retime operations apply to
the selected annotation, not the automatic analysis results.

Manual data is stored separately in the encrypted database (`manualButtons` per
project, `manualEvents` per video), with ownership checks and persistence rollback.
Clearing technical logs, their 2000-entry rollover, cache eviction and reanalysis
do not remove manual data. There is no silent truncation of manual records.

Original playback records the player's current media timestamp at the click,
with no exact frame claimed (frame 0/blank CSV frame cells). Frame analysis uses
the metadata of the frame actually displayed in Java, including its exact index
and the adapter's source PTS. If the decoder has no useful timestamps, the adapter
uses non-rounded source FPS as a fallback. Neither Python's internal FPS nor its
existing scientific time/metrics are changed. Source timestamps and legacy
analysis timestamps are intentionally separate; existing automatic logs retain
their original time basis. VFR fallback timing remains an estimate without PTS.

During frame batches, marks belong to the currently displayed video's session,
not the disabled video dropdown. Manual recording does not unlock automatic-log
review while analysis is running. On normal playback, double-click an annotation
to pause/seek; from Datos the original video reopens at its recorded source time.

## Datos and Exports

Datos separates Reportes Python from Eventos manuales. The latter selects a video
and supports reviewing, retiming, deleting and exporting annotations. Recording
is disabled there because no playback clock is present. Open intervals can be
finished by retiming them or by returning to their video/button.

CSV export is available per video or project and includes origin, mode, source
times, duration, known frames, timing bases and open/closed status. Unknown frames
remain blank. Text that could become an Excel formula is escaped for safe CSV
opening. The Python-generated workbook/CSV and its metrics are never overwritten
automatically or mixed with manual observations. Manual CSV is a separate export;
manual Excel/PDF sheets are not part of this alpha.

## Campo Abierto

OpenField is a project category for original-video playback, manual annotation
and preparation of polygon regions. Automatic processing and region-template
application are explicitly unavailable until the Python engine supports it.
No CrossMaze analysis, substitute scientific metrics or fake OpenField report is
produced. The authenticated frame API also rejects an explicit OpenField request.
The optional `experimentType` field rejects category/geometry disagreement.

No file in the original Python repository is edited, including the protected
`RunExperiment_per_frame.py`. Only the Java-owned `scripts/frame_sessions.py`
adapter adds source timestamps and the explicit experiment guard.

## Verification

Run `scripts/check-alpha.ps1` on Windows with Java 17, Maven, VLC and FFmpeg.
Tests use generated fractional-FPS videos and disposable databases. They cover
repeated points, intervals, edits, ownership, reload, independence from log limits,
CSV exports, OpenField guards, original/source versus native time, real UI button
creation, Data review and manual marking during native frame analysis. Existing
`check-functional.ps1`, `check-project-category.ps1` and `check-frame-batch.ps1`
remain regression checks. Linux UI execution still needs verification on Linux.

Before a broader alpha release, agree with the project owner on the OpenField
geometry, metrics, physical calibration and an example video/expected report.
