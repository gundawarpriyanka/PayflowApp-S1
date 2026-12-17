<#
.SYNOPSIS
  Stops the PayFlow processes started by start-all.ps1 (and only those).

.DESCRIPTION
  Reads payflow\.run\pids.json and stops each recorded process tree. With -ByPort it also stops
  whatever is still listening on the PayFlow ports (3100, 8100-8105) - use that only if you know
  nothing else of yours uses those ports.
#>
param([switch]$ByPort)
$root = Split-Path -Parent $PSScriptRoot
$pidFile = Join-Path $root ".run\pids.json"

function Stop-Tree([int]$id) {
  Get-CimInstance Win32_Process -Filter "ParentProcessId=$id" -ErrorAction SilentlyContinue | ForEach-Object { Stop-Tree $_.ProcessId }
  Stop-Process -Id $id -Force -ErrorAction SilentlyContinue
}

if (Test-Path $pidFile) {
  $pids = Get-Content $pidFile -Raw | ConvertFrom-Json
  foreach ($p in $pids.PSObject.Properties) {
    Stop-Tree ([int]$p.Value)
    Write-Host ("stopped {0,-18} (pid {1})" -f $p.Name, $p.Value)
  }
  Remove-Item $pidFile -Force
} else {
  Write-Host "No pid file found ($pidFile)." -ForegroundColor Yellow
}

if ($ByPort) {
  foreach ($port in 3100, 8100, 8101, 8102, 8103, 8104, 8105) {
    Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue | ForEach-Object {
      Stop-Tree $_.OwningProcess; Write-Host "stopped listener on port $port (pid $($_.OwningProcess))"
    }
  }
}
