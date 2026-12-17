<#
.SYNOPSIS
  Builds (if needed) and starts every PayFlow component locally.

.DESCRIPTION
  Starts, in dependency order:
    merchant-service :8101, ledger-service :8103, fraud-service :8105, analytics-service :8104,
    payment-service :8102, gateway :8100, web :3100
  By default each component opens in its own PowerShell window so students can watch the logs.
  With -Background the windows are hidden and logs go to payflow\logs\<component>.log.
  Process ids are saved in payflow\.run\pids.json so stop-all.ps1 can stop exactly these processes.

.EXAMPLE
  .\scripts\start-all.ps1            # build if jars are missing, start in separate windows
  .\scripts\start-all.ps1 -Rebuild   # force mvn package first
  .\scripts\start-all.ps1 -Background
  .\scripts\start-all.ps1 -Only gateway,payment-service
#>
param(
  [switch]$Rebuild,
  [switch]$Background,
  [string[]]$Only = @(),
  [switch]$SkipWeb,
  [int]$HealthTimeoutSeconds = 180
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$svcDir = Join-Path $root "services"
$logDir = Join-Path $root "logs"
$runDir = Join-Path $root ".run"
New-Item -ItemType Directory -Force $logDir, $runDir | Out-Null

if (-not (Test-Path (Join-Path $root ".env"))) {
  Write-Host "No .env found - generating one with scripts\init-env.ps1 (FRAUD_PROVIDER=mock)" -ForegroundColor Yellow
  & (Join-Path $PSScriptRoot "init-env.ps1")
}

$components = @(
  @{ Name = "merchant-service";  Kind = "java";   Dir = "services\merchant-service";  Port = 8101; Health = "http://127.0.0.1:8101/actuator/health" },
  @{ Name = "ledger-service";    Kind = "java";   Dir = "services\ledger-service";    Port = 8103; Health = "http://127.0.0.1:8103/actuator/health" },
  @{ Name = "fraud-service";     Kind = "python"; Dir = "fraud-service";              Port = 8105; Health = "http://127.0.0.1:8105/health" },
  @{ Name = "analytics-service"; Kind = "python"; Dir = "analytics-service";          Port = 8104; Health = "http://127.0.0.1:8104/health" },
  @{ Name = "payment-service";   Kind = "java";   Dir = "services\payment-service";   Port = 8102; Health = "http://127.0.0.1:8102/actuator/health" },
  @{ Name = "gateway";           Kind = "java";   Dir = "services\gateway";           Port = 8100; Health = "http://127.0.0.1:8100/actuator/health" },
  @{ Name = "web";               Kind = "node";   Dir = "web";                        Port = 3100; Health = "http://localhost:3100/" }
)
if ($Only.Count -gt 0) { $components = $components | Where-Object { $Only -contains $_.Name } }
if ($SkipWeb) { $components = $components | Where-Object { $_.Name -ne "web" } }

function Test-PortBusy([int]$port) {
  return [bool](Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue)
}

# ---- Build Java jars once (reactor) ----
$javaNeeded = $components | Where-Object { $_.Kind -eq "java" }
if ($javaNeeded) {
  $missing = $javaNeeded | Where-Object { -not (Get-ChildItem (Join-Path $root "$($_.Dir)\target\*.jar") -Exclude *plain*,*sources* -ErrorAction SilentlyContinue) }
  if ($Rebuild -or $missing) {
    Write-Host "Building Java services (mvn package -DskipTests)..." -ForegroundColor Cyan
    & mvn -q -B -f (Join-Path $svcDir "pom.xml") package -DskipTests
    if ($LASTEXITCODE -ne 0) { throw "Maven build failed" }
  }
}

# ---- Python virtualenvs ----
foreach ($c in ($components | Where-Object { $_.Kind -eq "python" })) {
  $dir = Join-Path $root $c.Dir
  if (-not (Test-Path (Join-Path $dir ".venv\Scripts\python.exe"))) {
    Write-Host "Creating virtualenv for $($c.Name)..." -ForegroundColor Cyan
    & py -3.12 -m venv (Join-Path $dir ".venv")
    $req = if (Test-Path (Join-Path $dir "requirements-dev.txt")) { "requirements-dev.txt" } else { "requirements.txt" }
    if (Test-Path (Join-Path $dir $req)) {
      & (Join-Path $dir ".venv\Scripts\python.exe") -m pip install -q -r (Join-Path $dir $req)
    } else {
      & (Join-Path $dir ".venv\Scripts\python.exe") -m pip install -q -e "$dir[dev]"
    }
  }
}

# ---- Node modules ----
foreach ($c in ($components | Where-Object { $_.Kind -eq "node" })) {
  $dir = Join-Path $root $c.Dir
  if (-not (Test-Path (Join-Path $dir "node_modules"))) {
    Write-Host "Installing npm packages for $($c.Name)..." -ForegroundColor Cyan
    Push-Location $dir; & npm install --no-audit --no-fund; Pop-Location
  }
}

$pidFile = Join-Path $runDir "pids.json"
$pids = @{}
if (Test-Path $pidFile) { (Get-Content $pidFile -Raw | ConvertFrom-Json).PSObject.Properties | ForEach-Object { $pids[$_.Name] = $_.Value } }

foreach ($c in $components) {
  if (Test-PortBusy $c.Port) {
    Write-Host ("{0,-18} port {1} already in use - skipping (already running?)" -f $c.Name, $c.Port) -ForegroundColor Yellow
    continue
  }
  $dir = Join-Path $root $c.Dir
  switch ($c.Kind) {
    "java" {
      $jar = Get-ChildItem (Join-Path $dir "target\*.jar") -Exclude *plain*,*sources* | Select-Object -First 1
      $cmd = "java -Xms64m -Xmx384m -jar `"$($jar.FullName)`""
    }
    "python" {
      $cmd = "& `".\.venv\Scripts\python.exe`" -m uvicorn app.main:app --host 127.0.0.1 --port $($c.Port)"
    }
    "node" {
      $cmd = "npm run dev"
    }
  }
  $title = "PayFlow - $($c.Name) :$($c.Port)"
  if ($Background) {
    $log = Join-Path $logDir "$($c.Name).log"
    $inner = "Set-Location `"$dir`"; $cmd *>&1 | Out-File -FilePath `"$log`" -Encoding utf8"
    $p = Start-Process powershell -ArgumentList "-NoProfile", "-Command", $inner -WindowStyle Hidden -PassThru
  } else {
    $inner = "`$Host.UI.RawUI.WindowTitle = '$title'; Set-Location `"$dir`"; $cmd"
    $p = Start-Process powershell -ArgumentList "-NoExit", "-NoProfile", "-Command", $inner -PassThru
  }
  $pids[$c.Name] = $p.Id
  Write-Host ("{0,-18} starting on port {1} (pid {2})" -f $c.Name, $c.Port, $p.Id) -ForegroundColor Green

  # Wait for health before starting dependants (keeps start order deterministic)
  $deadline = (Get-Date).AddSeconds($HealthTimeoutSeconds)
  $ok = $false
  while ((Get-Date) -lt $deadline) {
    try {
      $r = Invoke-WebRequest -Uri $c.Health -UseBasicParsing -TimeoutSec 3
      if ($r.StatusCode -lt 500) { $ok = $true; break }
    } catch { Start-Sleep -Milliseconds 1500 }
  }
  if ($ok) { Write-Host ("{0,-18} healthy" -f $c.Name) -ForegroundColor Cyan }
  else { Write-Host ("{0,-18} did not become healthy within {1}s - check its window/log" -f $c.Name, $HealthTimeoutSeconds) -ForegroundColor Red }
}

$pids | ConvertTo-Json | Set-Content -Encoding utf8 $pidFile

Write-Host ""
Write-Host "PayFlow URLs" -ForegroundColor Cyan
Write-Host "  Web (landing, merchant dashboard, admin, checkout): http://localhost:3100"
Write-Host "  API gateway:                                         http://localhost:8100"
Write-Host "  Admin login: admin@payflow.local / Admin@12345 (local only)"
