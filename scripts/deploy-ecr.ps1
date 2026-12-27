[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("dev", "prod")]
    [string]$Environment,

    [Parameter(Mandatory = $true)]
    [string]$Region,

    [string]$Tag = (git rev-parse --short HEAD)
)

$ErrorActionPreference = "Stop"
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$accountId = (aws sts get-caller-identity --query Account --output text)
$prefix = "clouddoc-$Environment"

aws ecr get-login-password --region $Region |
    docker login --username AWS --password-stdin "$accountId.dkr.ecr.$Region.amazonaws.com"

$services = @("identity", "document", "processing", "enrichment")
foreach ($service in $services) {
    $repository = "$prefix/$service-service"
    $image = "$accountId.dkr.ecr.$Region.amazonaws.com/$repository"

    docker build `
        --file "$repositoryRoot/services/$service-service/Dockerfile" `
        --tag "${image}:${Tag}" `
        --tag "${image}:latest" `
        $repositoryRoot

    docker push "${image}:${Tag}"
    docker push "${image}:latest"
}

Write-Host "Pushed CloudDoc images with tag $Tag"
