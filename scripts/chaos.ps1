# Push a demo tenant app into a failure mode (REST resource: /chaos/failures).
#   ./scripts/chaos.ps1 -Service payments -Mode function -Count 6   # exceptions, health stays UP
#   ./scripts/chaos.ps1 -Service orders   -Mode env                 # missing config / DB down -> health DOWN
#   ./scripts/chaos.ps1 -Service inventory -Mode deployment         # crash-looping revision -> health DOWN
#   ./scripts/chaos.ps1 -Service payments -Mode recover
param(
    [Parameter(Mandatory)][ValidateSet('payments', 'inventory', 'orders')][string]$Service,
    [Parameter(Mandatory)][ValidateSet('function', 'env', 'deployment', 'recover')][string]$Mode,
    [int]$Count = 5
)
$ErrorActionPreference = 'Stop'
$port = @{ payments = 8081; inventory = 8082; orders = 8083 }[$Service]
$url = "http://localhost:$port/chaos/failures"
function Start-Failure($body) {
    Invoke-RestMethod -Method Post $url -ContentType 'application/json' -Body ($body | ConvertTo-Json)
}
switch ($Mode) {
    'function'   { Start-Failure @{ type = 'FUNCTION'; count = $Count } }
    'env'        { Start-Failure @{ type = 'ENVIRONMENT' } }
    'deployment' { Start-Failure @{ type = 'DEPLOYMENT' } }
    'recover'    { Invoke-RestMethod -Method Delete $url }
}
