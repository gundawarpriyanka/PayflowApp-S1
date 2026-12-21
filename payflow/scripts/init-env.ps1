<#
.SYNOPSIS
  Generates payflow\.env (gitignored) with fresh random local secrets.

.DESCRIPTION
  All PayFlow services (Java and Python) read this ONE file from the repository root.
  - Internal service token, JWT signing secret, API-key pepper and data-encryption key are
    generated randomly on YOUR machine; nothing secret is committed to Git.
  - Fraud AI provider: pass -AzureOpenAIEnvFile (a file with AZURE_OPENAI_ENDPOINT,
    AZURE_OPENAI_API_KEY, AZURE_OPENAI_DEPLOYMENT) or -OpenAIApiKey to enable AI.
    Without either, FRAUD_PROVIDER=mock (fully offline, deterministic).

.EXAMPLE
  .\scripts\init-env.ps1
  .\scripts\init-env.ps1 -AzureOpenAIEnvFile C:\Projects\july\.secrets\azure-openai.env
  .\scripts\init-env.ps1 -OpenAIApiKey sk-... -OpenAIModel gpt-5.4-mini
  .\scripts\init-env.ps1 -Force   # overwrite an existing .env
#>
param(
  [string]$AzureOpenAIEnvFile = "",
  [string]$OpenAIApiKey = "",
  [string]$OpenAIModel = "gpt-5.4-mini",
  [string]$FraudProvider = "",
  [switch]$Force
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$target = Join-Path $root ".env"

if ((Test-Path $target) -and -not $Force) {
  Write-Host ".env already exists at $target (use -Force to regenerate)." -ForegroundColor Yellow
  exit 0
}

function New-Secret([int]$bytes = 32) {
  $b = New-Object byte[] $bytes
  [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
  return $b
}
function New-HexSecret([int]$bytes = 32) { -join ((New-Secret $bytes) | ForEach-Object { $_.ToString("x2") }) }

$azure = @{}
if ($AzureOpenAIEnvFile -and (Test-Path $AzureOpenAIEnvFile)) {
  Get-Content $AzureOpenAIEnvFile | Where-Object { $_ -match '^\s*[A-Z_]+=' } | ForEach-Object {
    $k, $v = $_ -split '=', 2; $azure[$k.Trim()] = $v.Trim()
  }
}

if (-not $FraudProvider) {
  if ($azure["AZURE_OPENAI_API_KEY"]) { $FraudProvider = "azure_openai" }
  elseif ($OpenAIApiKey) { $FraudProvider = "openai" }
  else { $FraudProvider = "mock" }
}

$lines = @(
  "# PayFlow local environment - generated $(Get-Date -Format s). DO NOT COMMIT.",
  "",
  "# --- Shared security secrets (random per machine) ---",
  "PAYFLOW_INTERNAL_TOKEN=$(New-HexSecret 32)",
  "PAYFLOW_JWT_SECRET=$(New-HexSecret 48)",
  "PAYFLOW_API_KEY_PEPPER=$(New-HexSecret 32)",
  "PAYFLOW_DATA_KEY=$([Convert]::ToBase64String((New-Secret 32)))",
  "",
  "# --- Behaviour ---",
  "PAYFLOW_DEV_MODE=true",
  "PAYFLOW_CHECKOUT_BASE_URL=http://localhost:3100",
  "PAYMENT_EXPIRY_MINUTES=15",
  "PENDING_RESOLVE_SECONDS=30",
  "FRAUD_TIMEOUT_SECONDS=10",
  "ADMIN_BOOTSTRAP_EMAIL=admin@payflow.local",
  "ADMIN_BOOTSTRAP_PASSWORD=Admin@12345",
  "",
  "# --- PostgreSQL (roles/passwords created by database\setup-database.ps1, local only) ---",
  "PAYFLOW_DB_HOST=localhost",
  "PAYFLOW_DB_PORT=5432",
  "PAYFLOW_DB_NAME=payflow",
  "",
  "# --- Fraud detection AI provider: rules | mock | openai | azure_openai ---",
  "FRAUD_PROVIDER=$FraudProvider",
  "AI_TIMEOUT_SECONDS=5",
  "OPENAI_API_KEY=$OpenAIApiKey",
  "OPENAI_MODEL=$OpenAIModel",
  "AZURE_OPENAI_ENDPOINT=$($azure['AZURE_OPENAI_ENDPOINT'])",
  "AZURE_OPENAI_API_KEY=$($azure['AZURE_OPENAI_API_KEY'])",
  "AZURE_OPENAI_DEPLOYMENT=$($azure['AZURE_OPENAI_DEPLOYMENT'])"
)
# Write UTF-8 WITHOUT BOM (works on Windows PowerShell 5.1 and PowerShell 7) so Java/Python parse the first key.
[System.IO.File]::WriteAllLines($target, $lines, (New-Object System.Text.UTF8Encoding($false)))

Write-Host "Created $target" -ForegroundColor Green
Write-Host "FRAUD_PROVIDER=$FraudProvider" -ForegroundColor Cyan

