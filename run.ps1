param(
    [ValidateSet("all", "server", "client", "build")]
    [string]$Mode = "all"
)

$ErrorActionPreference = "Stop"
$projectRoot = $PSScriptRoot
$sourceDir = Join-Path $projectRoot "src"
$buildDir = Join-Path $projectRoot ".build"

if (-not (Get-Command javac -ErrorAction SilentlyContinue)) {
    throw "javac was not found. Install JDK 17 or newer and add it to PATH."
}

New-Item -ItemType Directory -Force -Path $buildDir | Out-Null
$sources = Get-ChildItem -LiteralPath $sourceDir -Filter "*.java" | ForEach-Object FullName
if (-not $sources) {
    throw "No Java source files were found in the src directory."
}

Write-Host "Compiling Java sources..."
& javac -encoding UTF-8 -d $buildDir $sources
if ($LASTEXITCODE -ne 0) {
    throw "Compilation failed."
}
Write-Host "Build complete: $buildDir"

if ($Mode -eq "build") {
    exit 0
}

Push-Location $projectRoot
try {
    if ($Mode -eq "server") {
        & java -cp $buildDir GameServer
        exit $LASTEXITCODE
    }

    if ($Mode -eq "client") {
        & java -cp $buildDir GameClient
        exit $LASTEXITCODE
    }

    Write-Host "Starting the server and client..."
    Start-Process -FilePath "java" `
        -ArgumentList @("-cp", $buildDir, "GameServer") `
        -WorkingDirectory $projectRoot
    Start-Sleep -Milliseconds 800
    & java -cp $buildDir GameClient
    exit $LASTEXITCODE
}
finally {
    Pop-Location
}
