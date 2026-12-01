param([string]$JavaPath = 'C:\Program Files\Java\jdk-17\bin\java.exe')
$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
try {
    & mvn -q test-compile
    if ($LASTEXITCODE -ne 0) { throw 'Alpha compilation failed' }
    & mvn -q dependency:copy-dependencies '-DincludeScope=runtime' '-DoutputDirectory=target/runtime-libs'
    if ($LASTEXITCODE -ne 0) { throw 'Dependencies failed' }
    New-Item -ItemType Directory -Force -Path target/fixtures | Out-Null
    $fixture = Join-Path (Get-Location) 'target/fixtures/alpha-frames.mp4'
    & ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=size=320x240:rate=30000/1001' -t 3 -c:v libx264 -pix_fmt yuv420p $fixture
    if ($LASTEXITCODE -ne 0) { throw 'Fractional-FPS fixture failed' }
    $classpath = 'target/classes;target/test-classes;target/runtime-libs/*'
    & $JavaPath -cp $classpath com.phys.dungeonmiceapp.ManualEventChecks
    if ($LASTEXITCODE -ne 0) { throw 'Annotation persistence checks failed' }
    & $JavaPath -cp $classpath com.phys.dungeonmiceapp.AlphaFrameChecks $fixture
    if ($LASTEXITCODE -ne 0) { throw 'Native source-clock checks failed' }
    $fx = (Get-ChildItem "$env:USERPROFILE\.m2\repository\org\openjfx" -Recurse -Filter '*17.0.10-win.jar').FullName -join ';'
    & $JavaPath --module-path $fx --add-modules javafx.controls,javafx.fxml,javafx.media -cp $classpath com.phys.dungeonmiceapp.ManualZoneShortcutChecks
    if ($LASTEXITCODE -ne 0) { throw 'Zone keyboard controls failed' }
    & $JavaPath --module-path $fx --add-modules javafx.controls,javafx.fxml,javafx.media -cp $classpath com.phys.dungeonmiceapp.ManualEventUiChecks $fixture
    if ($LASTEXITCODE -ne 0) { throw 'Original video manual controls failed' }
    & $JavaPath --module-path $fx --add-modules javafx.controls,javafx.fxml,javafx.media -cp $classpath com.phys.dungeonmiceapp.ManualFrameUiChecks $fixture
    if ($LASTEXITCODE -ne 0) { throw 'Frame analysis manual controls failed' }
} finally { Pop-Location }
