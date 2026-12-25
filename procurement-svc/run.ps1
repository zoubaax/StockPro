# Start the local service with only the required settings from the ignored demo file.
$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    foreach ($line in Get-Content -LiteralPath '.env') {
        if ($line -match '^(STOCKPRO_PROCUREMENT_DB_PASSWORD|STOCKPRO_PROCUREMENT_DB_URL|STOCKPRO_OIDC_ISSUER|STOCKPRO_OIDC_CLIENT_ID)=') {
            $key, $value = $line -split '=', 2
            if (-not [Environment]::GetEnvironmentVariable($key)) {
                [Environment]::SetEnvironmentVariable($key, $value, 'Process')
            }
        }
    }
    Push-Location backend
    try {
        & .\mvnw.cmd -ntp -f ../procurement-svc/pom.xml spring-boot:run
        if ($LASTEXITCODE) { throw 'Unable to start procurement-svc.' }
    } finally {
        Pop-Location
    }
} finally {
    Pop-Location
}
