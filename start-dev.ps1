param(
    [string]$Profile = "h2",
    [int]$ApiPort = 8080,
    [int]$WebPort = 3000
)

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$JavaExe = "C:\Program Files\Android\Android Studio\jbr\bin\java.exe"
if (-not (Test-Path $JavaExe)) {
    $JavaExe = "java"
}
$JarPath = Join-Path $Root "backend\target\recordyourwork-1.0.0.jar"

if (-not (Test-Path $JarPath)) {
    Write-Error "Backend JAR not found at $JarPath. Build first with: cd backend; mvn -DskipTests package"
    exit 1
}

Write-Host "Starting RecordYourWork Backend ($Profile profile) on http://localhost:$ApiPort ..."
$backendProc = Start-Process -FilePath $JavaExe -ArgumentList "-jar", "`"$JarPath`"", "--spring.profiles.active=$Profile", "--server.port=$ApiPort" -PassThru -NoNewWindow

try {
    $env:WEB_PORT = "$WebPort"
    $env:API_PORT = "$ApiPort"
    Write-Host "Starting RecordYourWork Web UI on http://localhost:$WebPort ..."
    node (Join-Path $Root "web\server.mjs")
} finally {
    if ($backendProc -and -not $backendProc.HasExited) {
        Stop-Process -Id $backendProc.Id -Force
    }
}
