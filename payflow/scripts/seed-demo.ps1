<#
.SYNOPSIS
  Onboards GalaxyHub as a PayFlow merchant - exactly what a real business would do in the PayFlow
  dashboard - and writes the resulting credentials into GalaxyHub's .env file.

.DESCRIPTION
  Uses only PUBLIC PayFlow APIs through the gateway (http://localhost:8100):
    1. Register the merchant "GalaxyHub" (or log in if it already exists)
    2. Verify the e-mail address (simulated: link from the dev mailbox)
    3. Log in, make sure http://localhost:3000 is an allowed redirect origin
    4. Create a NEW secret API key (sk_test_...) and revoke older secret keys (key rotation)
    5. Register the webhook endpoint http://localhost:8080/api/webhooks/payflow (whsec_...)
    6. Write PAYFLOW_SECRET_KEY and PAYFLOW_WEBHOOK_SECRET into galaxyhub\.env
  Secrets are written to the .env file only and are never printed in full.
  Restart galaxyhub-api afterwards so it picks up the new key.

.EXAMPLE
  .\scripts\seed-demo.ps1
  .\scripts\seed-demo.ps1 -GalaxyHubEnvPath C:\Projects\july\galaxyhub\.env
#>
param(
  [string]$Gateway = "http://localhost:8100",
  [string]$MerchantEmail = "merchant@galaxyhub.local",
  [string]$MerchantPassword = "Merchant@12345",
  [string]$GalaxyHubEnvPath = "",
  [string]$StoreOrigin = "http://localhost:3000",
  [string]$WebhookUrl = "http://localhost:8080/api/webhooks/payflow"
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
if (-not $GalaxyHubEnvPath) { $GalaxyHubEnvPath = Join-Path (Split-Path -Parent $root) "galaxyhub\.env" }

function Invoke-PF([string]$Method, [string]$Path, $Body = $null, [string]$Token = "") {
  $headers = @{ "Accept" = "application/json" }
  if ($Token) { $headers["Authorization"] = "Bearer $Token" }
  $req = @{ Method = $Method; Uri = "$Gateway$Path"; Headers = $headers; ContentType = "application/json"; TimeoutSec = 20 }
  if ($null -ne $Body) { $req["Body"] = ($Body | ConvertTo-Json -Depth 6) }
  try {
    return Invoke-RestMethod @req
  } catch {
    $status = $null; $detail = $_.ErrorDetails.Message
    if ($_.Exception.Response) { $status = [int]$_.Exception.Response.StatusCode }
    $err = New-Object System.Exception("HTTP $status on $Method $Path : $detail")
    $err.Data["status"] = $status
    throw $err
  }
}
function Mask([string]$s) { if ($s.Length -le 12) { return "****" } return $s.Substring(0, 8) + "..." + $s.Substring($s.Length - 4) }
function Step([string]$msg) { Write-Host "-> $msg" -ForegroundColor Cyan }

try { Invoke-WebRequest "$Gateway/actuator/health" -UseBasicParsing -TimeoutSec 5 | Out-Null }
catch { throw "PayFlow gateway is not reachable at $Gateway. Start PayFlow first: .\scripts\start-all.ps1" }

# 1. Register (idempotent: an existing account just continues)
Step "Registering merchant GalaxyHub ($MerchantEmail)"
$verifyUrl = $null
try {
  $reg = Invoke-PF POST "/api/v1/auth/register" @{
    business_name = "GalaxyHub"; business_type = "E-commerce"; owner_name = "GalaxyHub Admin"
    email = $MerchantEmail; mobile = "9876543210"; website = $StoreOrigin; country = "IN"
    default_currency = "INR"; password = $MerchantPassword
  }
  Write-Host "   merchant_id: $($reg.merchant_id)  status: $($reg.status)"
  $verifyUrl = $reg.dev_verification_url
} catch {
  if ($_.Exception.Data["status"] -eq 409) { Write-Host "   already registered - continuing" -ForegroundColor Yellow }
  else { throw }
}

# 2. Verify e-mail (simulated)
if (-not $verifyUrl) {
  try {
    $mail = Invoke-PF GET "/api/v1/auth/dev-mailbox?email=$([uri]::EscapeDataString($MerchantEmail))"
    $items = if ($mail.data) { $mail.data } else { $mail }
    $verifyUrl = ($items | Where-Object { $_.link -match "verify-email" } | Select-Object -First 1).link
  } catch { }
}
if ($verifyUrl -and $verifyUrl -match "token=([^&]+)") {
  Step "Verifying e-mail (simulated inbox link)"
  try {
    $v = Invoke-PF POST "/api/v1/auth/verify-email" @{ token = [uri]::UnescapeDataString($Matches[1]) }
    Write-Host "   status: $($v.status)"
  } catch { Write-Host "   verification link already used - continuing" -ForegroundColor Yellow }
}

# 3. Login
Step "Logging in to the merchant dashboard API"
$login = Invoke-PF POST "/api/v1/auth/login" @{ email = $MerchantEmail; password = $MerchantPassword }
$token = $login.access_token
$me = Invoke-PF GET "/api/v1/merchants/me" -Token $token
Write-Host "   $($me.business_name) $($me.merchant_id) status=$($me.status)"
if ($me.status -ne "ACTIVE") { throw "Merchant is $($me.status), expected ACTIVE. Activate it in the admin portal first." }

$origins = @($me.allowed_redirect_origins)
if ($origins -notcontains $StoreOrigin) {
  Step "Allowing redirects back to $StoreOrigin"
  Invoke-PF PATCH "/api/v1/merchants/me" @{ allowed_redirect_origins = @($origins + $StoreOrigin | Where-Object { $_ }) } -Token $token | Out-Null
}

# 4. Secret key rotation
Step "Creating a new secret API key"
$existing = Invoke-PF GET "/api/v1/api-keys" -Token $token
$newKey = Invoke-PF POST "/api/v1/api-keys" @{ type = "SECRET" } -Token $token
Write-Host "   created secret key ending in $($newKey.secret.Substring($newKey.secret.Length - 4))"
foreach ($k in $existing.data) {
  if ($k.type -eq "SECRET" -and $k.status -eq "ACTIVE" -and $k.key_id -ne $newKey.key_id) {
    Invoke-PF POST "/api/v1/api-keys/$($k.key_id)/revoke" -Token $token | Out-Null
    Write-Host "   revoked old secret key $($k.key_id)"
  }
}
$publishable = ($existing.data | Where-Object { $_.type -eq "PUBLISHABLE" -and $_.status -eq "ACTIVE" } | Select-Object -First 1).display

# 5. Webhook endpoint
Step "Registering webhook endpoint $WebhookUrl"
$hooks = Invoke-PF GET "/api/v1/webhook-endpoints" -Token $token
foreach ($h in $hooks.data) { if ($h.url -eq $WebhookUrl) { Invoke-PF DELETE "/api/v1/webhook-endpoints/$($h.id)" -Token $token | Out-Null } }
$hook = Invoke-PF POST "/api/v1/webhook-endpoints" @{ url = $WebhookUrl } -Token $token

# 6. Write GalaxyHub .env
Step "Writing credentials to $GalaxyHubEnvPath"
$lines = @()
if (Test-Path $GalaxyHubEnvPath) { $lines = @(Get-Content $GalaxyHubEnvPath) }
function Set-EnvLine([string]$key, [string]$value) {
  $script:found = $false
  $script:lines = @($script:lines | ForEach-Object { if ($_ -match "^$key=") { $script:found = $true; "$key=$value" } else { $_ } })
  if (-not $script:found) { $script:lines += "$key=$value" }
}
Set-EnvLine "PAYFLOW_API_BASE_URL" $Gateway
Set-EnvLine "PAYFLOW_SECRET_KEY" $newKey.secret
Set-EnvLine "PAYFLOW_WEBHOOK_SECRET" $hook.signing_secret
New-Item -ItemType Directory -Force (Split-Path -Parent $GalaxyHubEnvPath) | Out-Null
[System.IO.File]::WriteAllLines($GalaxyHubEnvPath, [string[]]$lines, (New-Object System.Text.UTF8Encoding($false)))

Write-Host ""
Write-Host "GalaxyHub is onboarded to PayFlow." -ForegroundColor Green
Write-Host "  Merchant id        : $($me.merchant_id)"
Write-Host "  Publishable key    : $publishable"
Write-Host "  Secret key         : $(Mask $newKey.secret)  (saved to galaxyhub .env only)"
Write-Host "  Webhook secret     : $(Mask $hook.signing_secret)  (saved to galaxyhub .env only)"
Write-Host "  Merchant login     : $MerchantEmail / $MerchantPassword  (http://localhost:3100/login)"
Write-Host ""
Write-Host "Restart galaxyhub-api so it loads the new key." -ForegroundColor Yellow
