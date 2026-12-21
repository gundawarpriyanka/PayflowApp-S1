<#
.SYNOPSIS
  Runs every PayFlow automated test suite and prints a summary.

.DESCRIPTION
  - Java (gateway, merchant, payment, ledger): mvn verify  -> unit + integration tests on DB payflow_test
  - fraud-service and analytics-service: pytest            -> unit + API tests on DB payflow_test
  - web: npm run lint, npm test (Vitest)
  Tests never read secrets from .env. The running application (DB payflow) is not touched.
#>
param([switch]$SkipJava, [switch]$SkipPython, [switch]$SkipWeb)
$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
$results = [ordered]@{}

function Run([string]$name, [string]$dir, [scriptblock]$cmd) {
  Write-Host "`n=== $name ===" -ForegroundColor Cyan
  Push-Location $dir
  & $cmd
  $code = $LASTEXITCODE
  Pop-Location
  $results[$name] = if ($code -eq 0) { "PASS" } else { "FAIL (exit $code)" }
}

if (-not $SkipJava) {
  Run "java services (mvn verify)" (Join-Path $root "services") { mvn -B -q verify }
}
if (-not $SkipPython) {
  foreach ($svc in "fraud-service", "analytics-service") {
    $dir = Join-Path $root $svc
    if (-not (Test-Path "$dir\.venv\Scripts\python.exe")) {
      & py -3.12 -m venv "$dir\.venv"; & "$dir\.venv\Scripts\python.exe" -m pip install -q -r "$dir\requirements-dev.txt"
    }
    Run "$svc (pytest)" $dir { & .\.venv\Scripts\python.exe -m pytest -q }
  }
}
if (-not $SkipWeb) {
  $web = Join-Path $root "web"
  if (-not (Test-Path "$web\node_modules")) { Push-Location $web; npm install --no-audit --no-fund; Pop-Location }
  Run "web (eslint)" $web { npm run lint }
  Run "web (vitest)" $web { npm test }
}

Write-Host "`n=== SUMMARY ===" -ForegroundColor Cyan
$failed = $false
foreach ($k in $results.Keys) {
  $color = if ($results[$k] -eq "PASS") { "Green" } else { "Red"; $failed = $true }
  Write-Host ("{0,-32} {1}" -f $k, $results[$k]) -ForegroundColor $color
}
if ($failed) { exit 1 } else { exit 0 }
