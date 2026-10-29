param(
    [ValidatePattern('^[a-zA-Z0-9_]+$')][string]$Database = 'npjourney',
    [ValidateRange(1024,65535)][int]$Port = 8080
)
$ErrorActionPreference = 'Stop'
$keyFile = Join-Path $env:USERPROFILE '.npjourney\api-keys.properties'
if (-not (Test-Path -LiteralPath $keyFile)) { throw 'Private API key file is missing. Run Save-ApiKeys.ps1 first.' }
$root = Split-Path -Parent $PSScriptRoot
$dbPort = '5432'
$dbUser = 'npjourney'
$dotenv = Join-Path $root '.env'
if (Test-Path -LiteralPath $dotenv) {
    foreach ($line in [IO.File]::ReadAllLines($dotenv)) {
        if ($line -match '^\s*POSTGRES_PORT\s*=\s*([0-9]+)\s*$') { $dbPort = $matches[1] }
        if ($line -match '^\s*POSTGRES_USER\s*=\s*([a-zA-Z0-9_]+)\s*$') { $dbUser = $matches[1] }
    }
}
if (-not $env:JAVA_HOME) {
    $jdk = Get-ChildItem -LiteralPath (Join-Path $env:ProgramFiles 'Java') -Directory -Filter 'jdk-21*' -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($jdk) { $env:JAVA_HOME = $jdk.FullName }
}
$password = Read-Host 'PostgreSQL password (same one used in successful psql login)' -AsSecureString
$plain = [System.Net.NetworkCredential]::new('', $password).Password
if ([string]::IsNullOrEmpty($plain)) { throw 'Database password was empty.' }
$jwt = $env:JWT_SECRET
if ([string]::IsNullOrWhiteSpace($jwt)) {
    $bytes = New-Object byte[] 32
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $random.GetBytes($bytes) } finally { $random.Dispose() }
    $jwt = [Convert]::ToBase64String($bytes)
}
$previousJson = $env:SPRING_APPLICATION_JSON
$env:SPRING_APPLICATION_JSON = @{
    spring = @{ datasource = @{ url = "jdbc:postgresql://127.0.0.1:$dbPort/$Database"; username = $dbUser; password = $plain } }
    app = @{ jwt = @{ secret = $jwt } }
} | ConvertTo-Json -Depth 6 -Compress
Write-Host "Starting local API server. Database=$Database, DB port=$dbPort, HTTP port=$Port"
Write-Host 'Private API keys are loaded by Spring. They will not be printed.'
Push-Location -LiteralPath $PSScriptRoot
try {
    & .\gradlew.bat --no-daemon bootRun --args="--spring.profiles.active=local,fake,live-weather --server.port=$Port" --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Server exited with an error. Share the error with secrets removed.' }
}
finally {
    Pop-Location
    $env:SPRING_APPLICATION_JSON = $previousJson
    $plain = $null
}
