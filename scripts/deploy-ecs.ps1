[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("dev", "prod")]
    [string]$Environment,

    [Parameter(Mandatory = $true)]
    [string]$Region
)

$ErrorActionPreference = "Stop"
$prefix = "clouddoc-$Environment"
$cluster = "$prefix-cluster"

$services = @("identity", "document", "processing", "enrichment")
foreach ($service in $services) {
    aws ecs update-service `
        --cluster $cluster `
        --service "$prefix-$service" `
        --force-new-deployment `
        --region $Region `
        --query "service.serviceName" `
        --output text
}
