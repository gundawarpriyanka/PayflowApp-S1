<#
.SYNOPSIS
  Builds (if needed) and starts GalaxyHub locally: galaxyhub-api :8080 and galaxyhub-web :3000.

.DESCRIPTION
  Each component opens in its own PowerShell window (or hidden with -Background, logs in galaxyhub\logs).
  PIDs are stored in galaxyhub\.run\pids.json for stop-all.ps1.
  GalaxyHub takes payments through PayFlow: run payflow\scripts\seed-demo.ps1 once so that
  galaxyhub\.env contains PAYFLOW_SECRET_KEY and PAYFLOW_WEBHOOK_SECRET.
#>
param(
  [switch]$Rebuild,
  [switch]$Background,
  [switch]$SkipWeb,
  [int]$HealthTimeoutSeconds = 180
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$logDir = Join-Path $root "logs"; $runDir = Join-Path $root ".run"
New-Item -ItemType Directory -Force $logDir, $runDir | Out-Null

if (-not (Test-Path (Join-Path $root ".env"))) {
  Write-Host "No .env found - generating one with scripts\init-env.ps1" -ForegroundColor Yellow
  & (Join-Path $PSScriptRoot "init-env.ps1")
}
$envText = Get-Content (Join-Path $root ".env") -Raw
if ($envText -notmatch "(?m)^PAYFLOW_SECRET_KEY=sk_") {
  Write-Host "PAYFLOW_SECRET_KEY is not set yet - checkout will be disabled until you run payflow\scripts\seed-demo.ps1 and restart galaxyhub-api." -ForegroundColor Yellow
}

$apiDir = Join-Path $root "api"; $webDir = Join-Path $root "web"
$jar = Get-ChildItem (Join-Path $apiDir "target\*.jar") -Exclude *plain*,*sources* -ErrorAction SilentlyContinue | Select-Object -First 1
if ($Rebuild -or -not $jar) {
  Write-Host "Building galaxyhub-api (mvn package -DskipTests)..." -ForegroundColor Cyan
  & mvn -q -B -f (Join-Path $apiDir "pom.xml") package -DskipTests
  if ($LASTEXITCODE -ne 0) { throw "Maven build failed" }
  $jar = Get-ChildItem (Join-Path $apiDir "target\*.jar") -Exclude *plain*,*sources* | Select-Object -First 1
}
if (-not $SkipWeb -and -not (Test-Path (Join-Path $webDir "node_modules"))) {
  Push-Location $webDir; & npm install --no-audit --no-fund; Pop-Location
}

$components = @(
  @{ Name = "galaxyhub-api"; Dir = $apiDir; Port = 8080; Cmd = "java -Xms64m -Xmx384m -jar `"$($jar.FullName)`""; Health = "http://127.0.0.1:8080/actuator/health" }
)
if (-not $SkipWeb) {
  $components += @{ Name = "galaxyhub-web"; Dir = $webDir; Port = 3000; Cmd = "npm run dev"; Health = "http://localhost:3000/" }
}

$pids = @{}
foreach ($c in $components) {
  if (Get-NetTCPConnection -State Listen -LocalPort $c.Port -ErrorAction SilentlyContinue) {
    Write-Host ("{0,-14} port {1} already in use - skipping" -f $c.Name, $c.Port) -ForegroundColor Yellow; continue
  }
  if ($Background) {
    $log = Join-Path $logDir "$($c.Name).log"
    $inner = "Set-Location `"$($c.Dir)`"; $($c.Cmd) *>&1 | Out-File -FilePath `"$log`" -Encoding utf8"
    $p = Start-Process powershell -ArgumentList "-NoProfile", "-Command", $inner -WindowStyle Hidden -PassThru
  } else {
    $inner = "`$Host.UI.RawUI.WindowTitle = 'GalaxyHub - $($c.Name) :$($c.Port)'; Set-Location `"$($c.Dir)`"; $($c.Cmd)"
    $p = Start-Process powershell -ArgumentList "-NoExit", "-NoProfile", "-Command", $inner -PassThru
  }
  $pids[$c.Name] = $p.Id
  Write-Host ("{0,-14} starting on port {1} (pid {2})" -f $c.Name, $c.Port, $p.Id) -ForegroundColor Green
  $deadline = (Get-Date).AddSeconds($HealthTimeoutSeconds); $ok = $false
  while ((Get-Date) -lt $deadline) {
    try { $r = Invoke-WebRequest -Uri $c.Health -UseBasicParsing -TimeoutSec 3; if ($r.StatusCode -lt 500) { $ok = $true; break } }
    catch { Start-Sleep -Milliseconds 1500 }
  }
  if ($ok) { Write-Host ("{0,-14} healthy" -f $c.Name) -ForegroundColor Cyan }
  else { Write-Host ("{0,-14} not healthy after {1}s - check its window/log" -f $c.Name, $HealthTimeoutSeconds) -ForegroundColor Red }
}
$pids | ConvertTo-Json | Set-Content -Encoding utf8 (Join-Path $runDir "pids.json")
Write-Host "`nGalaxyHub store: http://localhost:3000" -ForegroundColor Cyan
