<#
.SYNOPSIS
  Creates the GalaxyHub PostgreSQL databases and application role (local development).

.DESCRIPTION
  GalaxyHub is a separate company from PayFlow, so it has its OWN databases:
    galaxyhub       runtime database
    galaxyhub_test  automated tests
  Owned by role gh_app (password gh_app_dev - LOCAL DEVELOPMENT ONLY).
  Tables are created by Flyway migrations when galaxyhub-api starts.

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

Invoke-Sql "postgres" @"
DO `$`$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'gh_app') THEN
    CREATE ROLE gh_app LOGIN PASSWORD 'gh_app_dev';
  ELSE
    ALTER ROLE gh_app LOGIN PASSWORD 'gh_app_dev';
  END IF;
END `$`$;
"@
Write-Host "  role   gh_app" -ForegroundColor Green

foreach ($db in @("galaxyhub", "galaxyhub_test")) {
  if ($Reset) {
    Invoke-Sql "postgres" "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '$db' AND pid <> pg_backend_pid();"
    Invoke-Sql "postgres" "DROP DATABASE IF EXISTS $db;"
    Write-Host "  dropped $db" -ForegroundColor Yellow
  }
  $exists = "SELECT 1 FROM pg_database WHERE datname = '$db';" | & $psql -X -tA -h $PgHost -p $Port -U $PostgresUser -d postgres
  if ($exists -ne "1") { Invoke-Sql "postgres" "CREATE DATABASE $db OWNER gh_app ENCODING 'UTF8';" }
  else { Invoke-Sql "postgres" "ALTER DATABASE $db OWNER TO gh_app;" }
  Invoke-Sql $db @"
CREATE SCHEMA IF NOT EXISTS shop AUTHORIZATION gh_app;
ALTER SCHEMA shop OWNER TO gh_app;
GRANT USAGE, CREATE ON SCHEMA shop TO gh_app;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA shop TO gh_app;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA shop TO gh_app;
GRANT ALL PRIVILEGES ON ALL FUNCTIONS IN SCHEMA shop TO gh_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA shop GRANT ALL ON TABLES TO gh_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA shop GRANT ALL ON SEQUENCES TO gh_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA shop GRANT ALL ON FUNCTIONS TO gh_app;
ALTER ROLE gh_app IN DATABASE $db SET search_path = shop;
REVOKE CONNECT ON DATABASE $db FROM PUBLIC;
GRANT CONNECT ON DATABASE $db TO gh_app;
"@
  Write-Host "  database $db (schema shop)" -ForegroundColor Green
}

Write-Host "`nGalaxyHub database setup complete." -ForegroundColor Cyan
