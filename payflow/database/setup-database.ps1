<#
.SYNOPSIS
  Creates the PayFlow PostgreSQL databases, schemas and per-service roles (local development).

.DESCRIPTION
  Creates two databases: payflow (runtime) and payflow_test (automated tests).
  Each PayFlow service gets its OWN schema and its OWN login role, so a service
  can never read another service's tables (database-level isolation).

    service            schema      role
    merchant-service   merchant    pf_merchant
    payment-service    payment     pf_payment
    ledger-service     ledger      pf_ledger
    fraud-service      fraud       pf_fraud
    analytics-service  analytics   pf_analytics

  Tables are NOT created here: each service creates its own tables with its own
  migrations (Flyway for Java, Alembic for Python) when it starts.

  The role passwords below are LOCAL DEVELOPMENT ONLY defaults. Never reuse them
  anywhere else. In Azure (Stage II) they come from Key Vault.

.EXAMPLE
  .\database\setup-database.ps1 -PostgresPassword postgres
#>
param(
  [string]$PostgresUser = "postgres",
  [string]$PostgresPassword = "postgres",
  [string]$PgHost = "localhost",
  [int]$Port = 5432,
  [switch]$Reset
)

$ErrorActionPreference = "Stop"

$psql = (Get-Command psql -ErrorAction SilentlyContinue).Source
if (-not $psql) {
  $psql = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue |
    Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
}
if (-not $psql) { throw "psql.exe not found. Install PostgreSQL 17 (see README) or add its bin folder to PATH." }

$env:PGPASSWORD = $PostgresPassword

function Invoke-Sql([string]$Database, [string]$Sql) {
  $Sql | & $psql -v ON_ERROR_STOP=1 -q -X -h $PgHost -p $Port -U $PostgresUser -d $Database
  if ($LASTEXITCODE -ne 0) { throw "psql failed on database '$Database'" }
}

$services = @(
  @{ Schema = "merchant";  Role = "pf_merchant" },
  @{ Schema = "payment";   Role = "pf_payment" },
  @{ Schema = "ledger";    Role = "pf_ledger" },
  @{ Schema = "fraud";     Role = "pf_fraud" },
  @{ Schema = "analytics"; Role = "pf_analytics" }
)

Write-Host "Using $psql" -ForegroundColor DarkGray

# 1. Roles (password = <role>_dev, local only)
foreach ($s in $services) {
  $r = $s.Role
  Invoke-Sql "postgres" @"
DO `$`$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '$r') THEN
    CREATE ROLE $r LOGIN PASSWORD '${r}_dev';
  ELSE
    ALTER ROLE $r LOGIN PASSWORD '${r}_dev';
  END IF;
END `$`$;
"@
  Write-Host "  role   $r" -ForegroundColor Green
}

# 2. Databases + schemas
foreach ($db in @("payflow", "payflow_test")) {
  if ($Reset) {
    Invoke-Sql "postgres" "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '$db' AND pid <> pg_backend_pid();"
    Invoke-Sql "postgres" "DROP DATABASE IF EXISTS $db;"
    Write-Host "  dropped $db" -ForegroundColor Yellow
  }
  $exists = "SELECT 1 FROM pg_database WHERE datname = '$db';" | & $psql -X -tA -h $PgHost -p $Port -U $PostgresUser -d postgres
  if ($exists -ne "1") { Invoke-Sql "postgres" "CREATE DATABASE $db ENCODING 'UTF8';" }
  Write-Host "  database $db" -ForegroundColor Green

  $sql = "REVOKE ALL ON SCHEMA public FROM PUBLIC;`n"
  foreach ($s in $services) {
    $sql += "GRANT CONNECT ON DATABASE $db TO $($s.Role);`n"
    $sql += "CREATE SCHEMA IF NOT EXISTS $($s.Schema) AUTHORIZATION $($s.Role);`n"
    $sql += "ALTER ROLE $($s.Role) IN DATABASE $db SET search_path = $($s.Schema);`n"
  }
  $sql += "REVOKE CONNECT ON DATABASE $db FROM PUBLIC;`n"
  Invoke-Sql $db $sql
  Write-Host "  schemas merchant, payment, ledger, fraud, analytics in $db" -ForegroundColor Green
}

Write-Host "`nPayFlow database setup complete." -ForegroundColor Cyan
