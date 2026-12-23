# Registers the three demo apps as tenants (admin credentials from the local profile). Safe to re-run:
# an already-registered app (HTTP 409) is reported and skipped.
# payments (acme, threshold 3) and orders (globex, threshold 3) trip easily; inventory (acme, threshold 8) needs more.
param([string]$Base = 'http://localhost:8080', [string]$Password = 'admin-local')
$ErrorActionPreference = 'Stop'
$h = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("admin:$Password")) }
$apps = @(
    @{ tenantId = 'acme';   appName = 'payments-service';  errorThreshold = 3; windowMinutes = 15; cooldownMinutes = 2; sources = @('SBA') },
    @{ tenantId = 'acme';   appName = 'inventory-service'; errorThreshold = 8; windowMinutes = 15; cooldownMinutes = 2; sources = @('SBA') },
    @{ tenantId = 'globex'; appName = 'orders-service';    errorThreshold = 3; windowMinutes = 15; cooldownMinutes = 2; sources = @('SBA') }
)
foreach ($a in $apps) {
    try {
        Invoke-RestMethod -Method Post "$Base/registrations" -Headers $h -ContentType 'application/json' -Body ($a | ConvertTo-Json) | Out-Null
        Write-Host "registered $($a.tenantId)/$($a.appName) threshold=$($a.errorThreshold)"
    } catch {
        if ($_.Exception.Response -and [int]$_.Exception.Response.StatusCode -eq 409) {
            Write-Host "already registered: $($a.appName)"
        } else { throw }
    }
}
