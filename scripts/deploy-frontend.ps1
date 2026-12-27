[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("dev", "prod")]
    [string]$Environment,

    [Parameter(Mandatory = $true)]
    [string]$Region,

    [Parameter(Mandatory = $true)]
    [string]$FrontendBucketName,

    [string]$CloudFrontDistributionId
)

$ErrorActionPreference = "Stop"
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$frontendRoot = Join-Path $repositoryRoot "frontend"

Push-Location $frontendRoot
try {
    npm ci
    npm run build -- --configuration production
}
finally {
    Pop-Location
}

$buildDirectory = Join-Path $frontendRoot "dist/clouddoc/browser"
if (-not (Test-Path $buildDirectory)) {
    $buildDirectory = Join-Path $frontendRoot "dist/clouddoc"
}

aws s3 sync $buildDirectory "s3://$FrontendBucketName" --delete

if ($CloudFrontDistributionId) {
    aws cloudfront create-invalidation `
        --distribution-id $CloudFrontDistributionId `
        --paths "/*"
}
