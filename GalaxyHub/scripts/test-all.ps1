<#
.SYNOPSIS
  Runs GalaxyHub's automated tests; with -E2E also the cross-company browser tests.

.DESCRIPTION
  - api: mvn verify (unit + integration on DB galaxyhub_test; PayFlow is stubbed in-process)
  - web: npm run lint, npm test (Vitest)
  - e2e (-E2E): Playwright. Requires PayFlow + GalaxyHub running and payflow\scripts\seed-demo.ps1 done.
#>
param([switch]$E2E, [switch]$SkipApi, [switch]$SkipWeb)
$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
$results = [ordered]@{}
function Run([string]$name, [string]$dir, [scriptblock]$cmd) {
  Write-Host "`n=== $name ===" -ForegroundColor Cyan
  Push-Location $dir; & $cmd; $code = $LASTEXITCODE; Pop-Location
  $results[$name] = if ($code -eq 0) { "PASS" } else { "FAIL (exit $code)" }
}
if (-not $SkipApi) { Run "api (mvn verify)" (Join-Path $root "api") { mvn -B -q verify } }
if (-not $SkipWeb) {
  $web = Join-Path $root "web"
  if (-not (Test-Path "$web\node_modules")) { Push-Location $web; npm install --no-audit --no-fund; Pop-Location }
  Run "web (eslint)" $web { npm run lint }
  Run "web (vitest)" $web { npm test }
}
if ($E2E) {
  $e2eDir = Join-Path $root "e2e"
  if (-not (Test-Path "$e2eDir\node_modules")) { Push-Location $e2eDir; npm install --no-audit --no-fund; npx playwright install chromium; Pop-Location }
  Run "e2e (playwright)" $e2eDir { npx playwright test }
}
Write-Host "`n=== SUMMARY ===" -ForegroundColor Cyan
$failed = $false
foreach ($k in $results.Keys) {
  $color = if ($results[$k] -eq "PASS") { "Green" } else { "Red"; $failed = $true }
  Write-Host ("{0,-24} {1}" -f $k, $results[$k]) -ForegroundColor $color
}
if ($failed) { exit 1 } else { exit 0 }
