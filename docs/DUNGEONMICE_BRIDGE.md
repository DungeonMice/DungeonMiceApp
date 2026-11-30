# Connecting the real DungeonMice Python app

## Flag Branch: Persistent Event Frames

The local `flag` branch starts from `api` and uses its unchanged per-frame engine.
Java writes a marker and compressed snapshot only for region transitions, the
initial/final frame and user pause events. It does not create a processed video
or retain every frame. A snapshot contains the video, detection and trajectory
JPEGs already supplied by Python, plus the native frame/time/region metadata.

Each analysis has an independent run ID. Its `markers.json` and `<frame>.frame`
files live in `%LOCALAPPDATA%\DungeonMice\events\<owner>\<video>\<run>`, outside
the Java/Python repositories. The marker file stores the original path, source
size/modification date, region configuration and completed/cancelled/failed state.
Only marker references and existing log metadata are persisted in the database;
images remain on disk. Reanalysis preserves prior runs. Storage grows with the
number of event frames, not the full frame count; saved events persist across
application restarts and are not the temporary rolling playback cache.

The Registros tab is unavailable throughout individual/batch processing, including
pauses. Once processing ends or is stopped, double-clicking an archived event
opens its exact saved frame in the workspace, with tabs for its three views.
Review does not seek/decode the source or call Python, so the snapshot remains
usable even if the original file is unavailable. Missing/corrupt snapshots show
an explicit error. Older diagnostic logs without an archive reference retain
the original timestamp-review behavior. Event viewing temporarily hides the
processing controls to keep the log list usable in compact windows.

Archive writes and event image reads run off the JavaFX thread; each snapshot
and marker manifest is published through a temporary file and atomic replacement
where supported. Cancelling leaves the events already captured, marked incomplete.
A forced exit can leave a run marked `running`; successfully published markers
remain readable. No original file in the separate Python project is edited.

Validation:

```powershell
.\scripts\check-flag-events.ps1
.\scripts\check-flag-events.ps1 -NativeVideoDirectory C:\Users\Usuario\Downloads\MorrisPool
.\scripts\check-frame-batch.ps1
```

The checks cover sparse event storage, exact timestamps/pixels, source removal,
separate owners/runs, missing snapshots, offline review after rebuilding the
workspace, log locking during processing/pauses, compact layout and batch runs.
The optional native-video check traverses a full Morris video past cache eviction
and verifies that the saved first event survives analyzer cleanup.

All adapter files live in the Java repository on branch `api`. No existing file in
`F:\JavaApps\DungeonMice` needs to be edited. RunExperiment, MouseTracker, EventLogic,
ExperimentVisualizer, the JSON loader and labyrinth report generation are imported
from that project in development, not reimplemented. Windows packages include an
unchanged copy of its engine; see `WINDOWS_INSTALLER.md`.

## Start

Run Java's `App` from IntelliJ or Maven. Java starts the real Python adapter in
the background, chooses an available loopback port and connects the UI
automatically. There is no separate terminal or URL to enter, and no connection
settings panel in the UI. The processing panel reports readiness; error details
remain available in its status tooltip. Processing is
disabled until the service reports ready; startup errors appear in the Python
panel without preventing the rest of the application from opening.

Closing Java cancels its transfers and shuts down only its own adapter and
analysis workers, including when closing during startup. Other local services
are not stopped. The shutdown endpoint requires a per-launch ownership token.

In development, the Python project defaults to the Java project's sibling `DungeonMice`. The
existing isolated environment is discovered automatically, including Windows'
Codex package cache redirect. Python and its existing `requirements.txt`, VLC
still need to be installed for source launches. Packaged EXE launches instead use
`backend/runtime/python/python.exe`, vendored dependencies, `backend/engine` and
`backend/scripts`, with no separate user Python installation. Only optional MP4
export requires FFmpeg. All adapters remain owned by the Java repository, not the
original Python source tree. The package runs Python in isolated UTF-8 mode with
bytecode writes disabled and a per-user working directory, not Program Files.

Optional IntelliJ VM options:

```text
-Ddungeonmice.python.project=F:\JavaApps\DungeonMice
-Ddungeonmice.python.executable=C:\my-venv\Scripts\python.exe
-Ddungeonmice.python.config=F:\JavaApps\DungeonMice\src\CrossMaze_control_s1.json
```

`DUNGEONMICE_PYTHON` can also select the interpreter. The application root is
discovered from the working directory or class/JAR location; override it with
`-Ddungeonmice.app.root=F:\JavaApps\DungeonMiceApp` when needed.

Choose a video and **Procesar video**, then an external NEW `.mp4` destination.
The output is always MP4, even when the original is MOV.

## Optional Manual Server

```powershell
& F:\JavaApps\DungeonMiceApp\scripts\start-dungeonmice-api.ps1
```

The launcher defaults to the isolated environment created at
`$env:LOCALAPPDATA\DungeonMice\api-venv`, the Python project at
`F:\JavaApps\DungeonMice`, and port 8765.

If Windows redirected the Codex-created environment into its package's local
cache, the launcher also checks that location. `-PythonPath` can always select an
explicit existing environment.

For a different environment or preset:

```powershell
& F:\JavaApps\DungeonMiceApp\scripts\start-dungeonmice-api.ps1 -PythonPath C:\my-venv\Scripts\python.exe -ConfigPath F:\JavaApps\DungeonMice\src\CrossMaze_control_s1.json
```

For development-only manual/external mode, set Java's VM option
`-Ddungeonmice.python.url=http://127.0.0.1:8765`. There is no editable URL in the UI. Java
will not start or shut down that external service. Do not run the old echo
example server on the same port.

## Behavior

- The Java Regions panel now supports adding, drawing, naming, recoloring,
  redrawing, editing and deleting polygons. Select **Agregar**, click the
  vertices on the paused video and choose **Guardar region**. At least three
  vertices form a polygon; the undo control removes the last vertex. Save or
  cancel the current draft before processing.
- Regions are persisted per video in the existing encrypted database. Only
  geometry and settings are stored, never video copies. Switching videos loads
  that video's own regions. Color is a Java editor setting; Python retains its
  original annotation colors. The overlap slider is passed as
  `overlap_threshold` in the original Python format.
- Coordinates use the original frame's pixel resolution, independent of window
  resizing, zoom, pan or VLC buffer padding. Resolution changes, duplicate names,
  crossed edges, out-of-bounds points and zero-area polygons are rejected. Java
  requires two saved polygons before submitting the current CrossMaze analysis.
- For CrossMaze's existing open/closed arm summary, use identifiers `este`,
  `oeste`, `norte` and `sur` as appropriate. Custom identifiers work for individual
  region metrics, but do not join the original open/closed arm classification.
- Processing displays progress such as `300/927 frames` and the final output
  generation phase. A full result is returned after analysis, not progressively
  displayed frames. Python validates custom regions before accepting the video
  upload and reports validation errors to Java instead of hiding the reason.
- The inspector separates **Regiones** and **Registros** into tabs, while the
  processing controls remain visible below. Video opening has an explicit loading
  indicator. Session logs are searchable, bounded to 2,000 entries per original,
  include timecodes, and survive navigation and application restarts through
  encrypted metadata persistence. They are not a replacement for scientific reports.
- Completed videos open in **Procesados** and remain accessible after switching
  tabs or restarting Java. The encrypted database stores external result paths
  and the original analysis region snapshot, not video data. **Ver resultado**
  retrieves the selected original's latest indexed output. Existing older outputs
  can be linked manually with **Vincular resultado** without creating copies.
- The HTTP contract is unchanged: POST metadata, PUT original video, receive result.
- Empty regions from legacy manual clients use the operator-selected preset
  (CrossMaze_control_s1.json by default); the new UI sends saved regions instead.
  This is NOT automatic maze/geometry detection; select the correct
  preset and parameters for your experiment before relying on scientific results.
- Supplied regions override the preset. Polygon points can be Java `{x,y}` objects
  or native `[x,y]` pairs; native CircleRegion/CircularFractionRegion objects pass
  through to the original loader for validation.
- Each job runs the ORIGINAL `RunExperiment.process_single_video` in a separate
  worker process. Only that worker's RunExperiment display binding is redirected:
  its annotated `frame` images are written to an MP4 instead of opening OpenCV
  windows. The tracker and scientific event logic remain unchanged.
- The result is a full MP4 (H.264 video with a silent AAC clock track), not an echo of the input.
  On Windows and Linux, FFmpeg must be on PATH and include libx264. The adapter
  pipes annotated BGR frames directly into FFmpeg and creates H.264/AAC in one
  pass, with two encoding threads and pipe backpressure. No intermediate MP4 or
  whole-video frame cache is created; OpenCV's H.264 encoder is not used.
  Original sound is not analyzed or returned. There
  is still NO frame-by-frame HTTP streaming.
- Existing Excel/trajectory/heatmap generation runs inside the job's OS temporary
  directory. The server logs a frame/region/tracking summary. Only the video is
  returned by API v1; reports and working files are deleted after the response.
  Retrieval/persistence of analysis reports is a separate future API change.
- One analysis job runs at a time. Overlapping uploads receive HTTP 503. A Java
  disconnect or a timeout terminates its worker and cleans its temporary directory.
- No videos, caches, settings or `__pycache__` are written to the Python project.
  Neither source files nor the original preset JSON are modified.
- The adapter preserves existing algorithm behavior, including its current warmup,
  integer FPS calculation and handling of `end_time`. It does not repair or alter
  scientific logic during integration.

## Project-wide regions and batch processing

In Video > Regiones, **Aplicar a todos** copies the saved regions of the current
video into the other videos in the selected project. By default existing regions
are kept, preserving individual exceptions. Selecting **Reemplazar tambien las
regiones existentes** explicitly replaces them. Copies are independent and can
be edited or removed per video afterwards. All region changes persist together.
Coordinates remain in original pixels: templates require the same resolution
and framing. The Python adapter rejects incompatible dimensions; it never
silently scales polygons or analyzes with mismatched coordinates.

**Exportar todos**, inside the optional MP4 export section, takes a snapshot of every video's own valid saved regions
(two or more CrossMaze polygons, or one Morris quadrant) and asks once for an external output directory. Videos are sent
sequentially to the same Python API. Existing results are not overwritten;
duplicate basenames receive numeric suffixes. Each completed result is immediately
indexed in **Procesados**, including the regions used for that run. Failure of
one video is logged against that video and the remaining videos continue. Cancel
or navigation stops the current analysis and does not start further videos;
already completed results remain available. No original videos are moved or
copied into either repository. `scripts/check-api.ps1` includes batch transport,
failure, cancellation, ownership and independent-region persistence checks.

## On-demand frame analysis

The primary Video action is **Procesar por frames**. It calls the pulled Python
`src/RunExperiment_per_frame.py` / `VideoAnalyzer` without modifying that source.
The player starts automatically as frames arrive; it does not open a Save dialog,
upload a video or generate/register a processed MP4. Play requests frames sequentially, paced by source
FPS when processing is fast enough. Pause stops requesting new frames (one
already in flight may finish). Previous/next and the timeline revisit cached
frames without reanalysis; zoom and pan work in the frame viewport. Region
entry/exit transitions are appended to the original video's activity log.

No video is uploaded or encoded to MP4 in this mode: the local service opens the
original path and returns the JPEG-rendered views of one frame plus index, timestamp, position
and region-state metadata per request. There is no audio in frame analysis.
The adapter clears the engine's otherwise unbounded full-frame `_cache` after
each `next()` while leaving the tracker/event state intact. It keeps at most
120 compressed frames and 32 MiB per session. The timeline reflects the exact
available cache window; older frames are not silently reanalyzed. Engine
`processed_count`/`get()` are not used by the adapter: its own absolute count
and bounded cache define the API. Other engine configuration/scientific behavior
is preserved, including the preset warmup. Sessions are ephemeral, not added to
the persistent MP4 library in **Procesados**. The old export workflow is explicitly
separate under the collapsed **Exportacion MP4 (opcional)** section, using
**Exportar MP4** / **Exportar todos**. **Ver MP4 guardado** opens only a previous
explicitly exported result. FFmpeg is checked only when exporting MP4; frame
analysis does not require FFmpeg. Session metadata identifies the actual native
engine as `RunExperiment_per_frame.VideoAnalyzer`, checked by the integration tests.

Frame sessions hold the same single-analysis slot as MP4 jobs. Cancel, navigation
and app shutdown close them; idle sessions expire after five minutes. The
loopback API requires the privately generated application token in
`X-DungeonMice-Token` before accepting a local path. Automatic Python startup
shares this token with Java without logging it. For a manually started service,
set matching `DUNGEONMICE_SHUTDOWN_TOKEN` and Java
`-Ddungeonmice.python.token=...`; the ordinary MP4 endpoints remain compatible.

Protocol: authenticated `POST /api/v1/frame-sessions` takes
`{sessionId: <32 lowercase hex characters>, sourcePath, regions}` and returns
dimensions/FPS/total frames. `GET /api/v1/frame-sessions/{id}/next` processes
exactly one frame, or returns 204 at EOF. `GET .../{index}` returns a cached
one-based frame, or 410 when evicted. Successful frames use content type
`application/vnd.dungeonmice.frame`: four-byte big-endian metadata length,
UTF-8 JSON metadata, then JPEG bytes. `GET .../{id}` returns session/cache
statistics; `DELETE .../{id}` releases the capture and cache. Only one session
can exist at a time. Request bodies and returned frames are bounded.

Run `scripts/check-frames.ps1` against CrossMaze to check the real Python engine,
warmup, rendered pixels, region metadata, cache eviction, pause, authentication,
shutdown and main-UI navigation, including compact/large screenshots. It leaves
the original video and Python source untouched and uses a disposable database.

## Morris Regions and Synchronized Views

In Video > Regiones choose **Cuadrante (Morris)**, then Agregar. Mark the pool
center, move the pointer to preview the radius line and confirm its endpoint.
The line displays the original-pixel radius and rotates with the target sector.
The angle slider and +/- controls rotate a single 90-degree quadrant; the
quadrant menu sets the four cardinal quarters and clears its selection for custom
angles. Completed geometry is not changed by accidental video clicks. Use the
redraw icon to explicitly mark a new center/radius. Saving is blocked until a
valid radius is confirmed; cancelling preserves the saved geometry.
Centro X/Y, Radio and Angulo remain available inside the collapsed **Ajustes
precisos** section. When a Morris quadrant already exists, Agregar edits that
same region rather than creating another. Morris requires one region and replacing
existing regions is confirmed explicitly. Existing per-video edit, delete,
apply-to-project, region snapshots and batch export remain available.
The stored/API geometry is native `CircularFractionRegion` with `fraction: 0.25`,
not a polygon approximation. Only the Java preview uses a sampled arc. Geometry
must fit the original image; invalid radii, dimensions and angular spans are
rejected. CrossMaze polygon data remains backward compatible.

The adapter chooses MorrisPool for one 90-degree sector, and CrossMaze for two
or more polygons, in both frame and MP4 processing. When the running service's
preset is for another experiment it loads the matching original preset
(`MorrisPool_escopolamina_s1.json` or `CrossMaze_control_s1.json`). This is preset
selection, not automatic pool detection; treatment/tracker/warmup defaults come
from that preset and must be reviewed for scientific use. A custom preset of the
matching type is retained. No source or configuration file in Python is edited.

The live frame player has **Video / Deteccion / Trayectoria** tabs. The original
frame engine discards the return value of `draw_trajectory_on_mask`; the external
adapter wraps that visualizer instance method to retain its native output and
a raw-mask copy. Native tracking and region calculations are not changed.
All views of a frame are JPEG-encoded into one packet and one cache entry, with
`images: [{id, offset, length}]` metadata followed by concatenated image bytes.
Java validates descriptors and decodes views in the background. Tab changes
select already received images, without another request, advancing analysis or
restarting the session. Cached backward navigation restores all views for that
same frame. The 120-entry / 32-MiB limit applies to the combined views.
The trajectory may be empty during warmup or before tracking starts; the timecode
marks warmup. View tabs are inside the live player; leaving the Video workspace
still closes the ephemeral analysis session.

Tests cover two-click Morris creation, native geometry persistence/editing,
per-video independence, project-wide region copies, one-region batch validation,
native Morris engine selection, synchronized view packets, and view changes in
the main Java UI with a paused tracker. CrossMaze and MorrisPool have been checked
with actual recordings. The Morris check uses the six 320x240 MJPEG AVI files
under `Downloads/MorrisPool`, including their nested directories, verifies the
first 26 seconds through warmup and tracked positions, decodes all three views,
checks pause/cache/session cleanup and preserves the originals' SHA-256 hashes.
The main UI and two-click region editor are also checked against a real Morris
recording. These are integration checks, not validation of scientific metrics.

Run `scripts/check-frames.ps1 -Experiment MorrisPool -VideoDirectory
'C:\Users\Usuario\Downloads\MorrisPool' -AllVideos` to repeat this check. Without
`-AllVideos` only the first supported video is checked. The harness supports
MOV, AVI, MP4, MKV and M4V, recursively finds videos, and checks UI dimensions
against the region metadata instead of assuming CrossMaze's 1280x720 frames.

## Project-Wide Frame Analysis

### Timestamped Activity

Individual and batch frame analysis now retain the native packet's exact
`time` (seconds) and one-based frame index alongside each event. They do not use
the disposed VLC player's clock. Region transitions, pause and completion entries
display `HH:MM:SS.mmm` and the frame number. Repeated messages at different instants
are preserved. Each video retains up to 2,000 recent entries in its existing
encrypted database document, with owner checks and deep-copy isolation. Writes
are coalesced every 750 ms and flushed on navigation, batch completion and close.
Clearing the log also clears its stored history. Only metadata is persisted.

The batch inspector follows the currently analyzed video's history. Double-click
an actual log row to review its time. Cached analysis frames are reviewed without
advancing the analyzer or lowering its progress. Older/uncached records open a
paused original-video view inside the main workspace at the saved time,
explicitly labeled `Original`, with **Volver al analisis** to restore the same
paused session. No extra window is created. Navigation/cancel closes this review
and its decoder. This review never pretends to reconstruct an evicted annotated
frame. The analysis is
paused, not restarted or re-exported. Original playback can also seek directly.
The Processed library displays the source video's saved history and seeks the
selected saved MP4 on double-click. Records lacking historical metadata cannot
be recovered retroactively; processing again produces correctly timed entries.
The existing individual and global progress bars remain unchanged.

`ProcessedVideoChecks` verifies persisted times/frames, owner isolation, repeated
events, timecode formatting and actual paused seeking from a processed log row.
`FrameUiChecks` checks native individual timestamps and bounded cached review;
`FrameBatchUiChecks` checks separate nonzero completion times/frames for each
video in the queue. The original Python engine is not modified.

Project creation/editing now requires choosing **CrossMaze** or **Piscina de
Morris** from the category dropdown. The database stores stable category values
`CrossMaze` / `MorrisPool`, while the form displays readable labels. A typed
project's region editor only offers its matching geometry: polygons for CrossMaze
or one circular 90-degree quadrant for Morris. Both interactive processing and
optional batch MP4 export validate regions against the selected project type.

Changing category never converts or deletes existing regions. A confirmation
warns about incompatible saved shapes; these remain visible but must be reviewed
before processing. Legacy free-text/empty categories are not silently migrated:
their existing region editor keeps its previous automatic behavior until the
user explicitly selects a supported category when editing the project.
`scripts/check-project-category.ps1` checks dropdown creation/editing, persistence,
geometry restrictions, incompatible-category confirmation and legacy preservation
against a disposable database and synthetic video.

**Procesar todos** in the main processing panel confirms replacement of existing
per-video regions, copies the selected video's saved regions to every project
video, and processes them sequentially using the native per-frame engine. Region
editing must be saved or cancelled first. Videos must share resolution and camera
framing; incompatible/missing videos fail individually and the queue continues.
Individual region editing remains available after processing or cancellation.

The progress bar combines the current video's frame fraction with finished
videos. Its label shows the video number, filename and percentage; the final
summary counts successes and failures. The live view retains the three analysis
tabs, pause/resume and bounded cached navigation. A session is closed and its
capture released before the next video starts. Cancel and workspace navigation
stop the queue; a replacement session waits for cleanup of the previous one.
If cleanup fails, the batch stops instead of opening conflicting native sessions.

The batch reads original paths and does not create/export MP4s or register fake
processed-video results. Frame caches remain ephemeral; logs are available for
each video during the session. Optional **Exportar todos** remains a separate,
collapsed MP4 export action. `scripts/check-frame-batch.ps1` tests confirmation,
region replacement, progress, pause/views, sequential session release, failure
continuation, cancellation/restart and navigation with short synthetic AVI files
and an isolated database. It does not modify the original Python application.

## Existing Adapter Files

`scripts/dungeonmice_api_bridge.py` is the real processing adapter.
`scripts/start-dungeonmice-api.ps1` starts it with the selected environment/preset.
The existing `scripts/python_api_example.py` supplies the HTTP transport only.
`ManagedPythonBridge` owns automatic startup/shutdown from Java.
`scripts/check-python-autostart.ps1` verifies lifecycle and actual `App` startup
against a disposable database. Its optional `-TestVideo` verifies shutdown
during real analysis without retaining the result.
`scripts/check-functional.ps1` includes drawing/editing, coordinate mapping and
database reload checks, plus processed-library navigation, owner isolation,
missing-file handling, log filtering and compact/large UI screenshots.
`scripts/check-dungeonmice-bridge.ps1 -CustomRegions`
tests the real Python engine with regions created through Java controls on a
CrossMaze clip, checks the returned region identifiers, and removes all test
videos and results afterwards.

Video encoding uses FFmpeg's rawvideo input and libx264 encoder:
https://ffmpeg.org/ffmpeg-formats.html#rawvideo and
https://ffmpeg.org/ffmpeg-codecs.html#libx264_002c-libx264rgb.
`scripts/test_mp4_encoder.py` verifies real H.264/AAC output, dimensions, frame
count and decoded pixels while OpenCV's VideoWriter is unavailable.

## Persistent Frame Analysis Reports (1.0.8)

Once a frame session reaches EOF after every expected frame, its authenticated
`GET /api/v1/frame-sessions/{id}/reports` endpoint calls the unchanged native
labyrinth's `process_video` writer with accumulated scientific state. It does not
reanalyze frames. Native XLSX and trajectory/heatmap PNGs are generated in an owned
temporary directory, never beside the source video or in the Python checkout.
The adapter supplies workbook values in `report.json` for the Java preview/PDF.
Requests before completion are rejected. Repeated retrieval returns the same ZIP.

Before closing the session, Java securely extracts the bounded report ZIP under
the event run's `reports` folder, then publishes the completed run. The Datos tab
lists completed reports per video/user, previews sheets, saves the original XLSX
and exports a paginated PDF with native data and plots using Apache PDFBox.
Reports remain accessible after Python exits or Java restarts. This applies to
individual frame analysis and every completed item in a frame batch. Interrupted
or failed runs do not publish complete reports. Old analyses must be rerun because
their native Excel and trajectory state were not retained by previous versions.
Optional legacy MP4 API exports still return the MP4 only.

### CSV/XLSX File Preview (1.0.9)

Datos now opens the selected video, or the first video with saved reports when
none is selected. The native XLSX values remain visible in all worksheet tabs,
with spreadsheet column labels and wrapped/tooltipped cells. Native CSV output
is also supported. The original analysis engine remains unchanged.

`Cargar CSV / Excel` selects an existing report and calls authenticated
`POST /api/v1/report-preview` with its local path. The adapter accepts only CSV
or XLSX up to 32 MB, bounds XLSX uncompressed size and preview cell count, and
returns the unmodified source bytes plus parsed sheet data. CSV supports quoted
fields/newlines, comma/semicolon/tab/pipe separators, UTF-8 BOM and Windows-1252.
Java stores imports under the current video's owned event/report area. Preview,
native-format save and PDF export continue working after Python stops; imports
require the automatically started Python service. Source report files and videos
are not modified. Old unretained reports can be imported instead of reanalysis.
Old stored previews are refreshed once from their actual workbook when Python is
available, preserving the original report bytes and analysis date. Native SUM
total formulas without cached Excel results are interpreted with OpenPyXL's
tokenizer/range parser for display. Other uncached formulas remain visible as
formula text rather than silently becoming empty cells; cached results are used
when present. No arbitrary formula code is executed.

`NativeReportChecks` runs real native analysis, verifies report gating/persistence,
owner isolation, PDF contents/rendering and unchanged source videos. `ReportUiChecks`
checks the saved native workbook in compact/desktop UI without a Python connection.
