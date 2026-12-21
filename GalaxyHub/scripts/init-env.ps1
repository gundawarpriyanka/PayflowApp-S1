<#
.SYNOPSIS
  Generates galaxyhub\.env (gitignored) with fresh random local secrets.

.DESCRIPTION
  galaxyhub-api reads this ONE file from the repository root.
  - GALAXYHUB_JWT_SECRET is generated randomly on YOUR machine (nothing secret is committed).
  - PAYFLOW_SECRET_KEY and PAYFLOW_WEBHOOK_SECRET are left EMPTY on purpose: they are issued by PayFlow
    (GalaxyHub is a separate company) and are filled in later by payflow\scripts\seed-demo.ps1.
  Secret values are never printed.

.EXAMPLE
  .\scripts\init-env.ps1
  .\scripts\init-env.ps1 -Force   # overwrite an existing .env (PayFlow keys must then be re-seeded)
#>
param(
  [string]$PayFlowApiBaseUrl = "http://localhost:8100",
  [string]$PublicUrl = "http://localhost:3000",
  [switch]$Force
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$target = Join-Path $root ".env"

if ((Test-Path $target) -and -not $Force) {
  Write-Host ".env already exists at $target (use -Force to regenerate)." -ForegroundColor Yellow
  exit 0
}

function New-HexSecret([int]$bytes = 32) {
  $b = New-Object byte[] $bytes
  $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
  try { $rng.GetBytes($b) } finally { $rng.Dispose() }
  return -join ($b | ForEach-Object { $_.ToString("x2") })
}

$lines = @(
  "# GalaxyHub local environment - generated $(Get-Date -Format s). DO NOT COMMIT.",
  "",
  "# --- Customer session signing key (random per machine, HS256, >= 32 chars) ---",
  "GALAXYHUB_JWT_SECRET=$(New-HexSecret 48)",
  "",
  "# --- PayFlow integration (filled in by payflow\scripts\seed-demo.ps1) ---",
  "PAYFLOW_API_BASE_URL=$PayFlowApiBaseUrl",
  "PAYFLOW_SECRET_KEY=",
  "PAYFLOW_WEBHOOK_SECRET=",
  "",
  "# --- Public URL of galaxyhub-web (PayFlow return/cancel URLs) ---",
  "GALAXYHUB_PUBLIC_URL=$PublicUrl"
)

# UTF-8 WITHOUT BOM (Spring reads the file as .properties)
[System.IO.File]::WriteAllLines($target, [string[]]$lines, (New-Object System.Text.UTF8Encoding($false)))
Write-Host "Wrote $target (secrets not shown)." -ForegroundColor Green
Write-Host "Next: start PayFlow and run payflow\scripts\seed-demo.ps1 to fill PAYFLOW_SECRET_KEY / PAYFLOW_WEBHOOK_SECRET." -ForegroundColor Cyan
