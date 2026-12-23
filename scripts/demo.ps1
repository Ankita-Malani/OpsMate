# End-to-end demo against docker-compose.full.yml (local profile):
#   register 3 tenant apps -> break them in the three ways -> wait for incidents -> approve a remediation.
# Prereq: docker compose -f docker-compose.full.yml up -d --build   (wait ~1-2 min until opsmate is up)
$ErrorActionPreference = 'Stop'
$base = 'http://localhost:8080'
function Get-Auth([string]$user, [string]$pw) { @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("${user}:$pw")) } }
$viewer = Get-Auth 'viewer' 'viewer-local'
$approver = Get-Auth 'approver' 'approver-local'

Write-Host '1) Registering tenants...'
& "$PSScriptRoot/register-tenants.ps1"

Write-Host '2) Waiting 40s so SBA registers the apps and takes its baseline error counts...'
Start-Sleep -Seconds 40

Write-Host '3) Function failure: payments-service throws 6 exceptions (health stays UP, threshold 3)'
& "$PSScriptRoot/chaos.ps1" -Service payments -Mode function -Count 6
Write-Host '   Environment failure: orders-service loses config/DB (health DOWN, threshold 3, DOWN weight 5)'
& "$PSScriptRoot/chaos.ps1" -Service orders -Mode env
Write-Host '   Minor blip: inventory-service throws 2 exceptions (threshold 8 -> recorded, NOT major)'
& "$PSScriptRoot/chaos.ps1" -Service inventory -Mode function -Count 2

Write-Host '4) Waiting for the pipeline (SBA poll 15s -> Kafka -> anomaly -> AI)...'
$deadline = (Get-Date).AddSeconds(120)
do {
    Start-Sleep -Seconds 5
    $incidents = @(Invoke-RestMethod "$base/incidents?limit=10" -Headers $viewer)
} while ($incidents.Count -lt 2 -and (Get-Date) -lt $deadline)

Write-Host '--- Anomalies (major or not) ---'
Invoke-RestMethod "$base/anomalies?limit=10" -Headers $viewer | Format-Table appName, errorCount, threshold, major, createdAt
Write-Host '--- Incidents ---'
$incidents | ConvertTo-Json -Depth 5

$proposed = Invoke-RestMethod "$base/remediations?status=PROPOSED" -Headers $viewer
$rem = if ($proposed -is [array]) { $proposed[0] } else { $proposed }
if ($rem) {
    Write-Host "5) Approving remediation $($rem.id) ($($rem.action)) as 'approver'..."
    Invoke-RestMethod -Method Put "$base/remediations/$($rem.id)/decision" -Headers $approver -ContentType 'application/json' `
        -Body (@{ decision = 'APPROVED' } | ConvertTo-Json) | ConvertTo-Json
} else {
    Write-Host '5) No remediation was proposed.'
}
Write-Host "SBA UI: http://localhost:9090 (admin / admin-local)   Swagger: $base/swagger-ui.html (viewer / viewer-local)"
Write-Host 'Reset the apps with: ./scripts/chaos.ps1 -Service <payments|inventory|orders> -Mode recover'
