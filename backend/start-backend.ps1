$ErrorActionPreference = 'Stop'

$backendDir = $PSScriptRoot
$envFile = Join-Path $backendDir '.env.local'
$requiredNames = @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD')

function Write-LaunchError {
    param([string]$Message)
    Write-Host $Message -ForegroundColor Red
    exit 1
}

if (-not (Test-Path -LiteralPath $envFile)) {
    Write-LaunchError @"
Local settings file was not found:
  $envFile

Copy backend\.env.example to backend\.env.local and fill in DB_URL, DB_USERNAME, and DB_PASSWORD.
"@
}

$loaded = @{}
$lineNumber = 0
try {
    foreach ($rawLine in Get-Content -LiteralPath $envFile) {
        $lineNumber++
        $line = $rawLine.Trim()
        if ($line.Length -eq 0 -or $line.StartsWith('#')) {
            continue
        }

        $separator = $line.IndexOf('=')
        if ($separator -lt 1) {
            Write-LaunchError "Invalid line ${lineNumber} in .env.local. Expected NAME=value."
        }

        $name = $line.Substring(0, $separator).Trim()
        $value = $line.Substring($separator + 1).Trim()
        if ($value.Length -ge 2) {
            $quote = $value[0]
            if (($quote -eq '"' -or $quote -eq "'") -and $value[-1] -eq $quote) {
                $value = $value.Substring(1, $value.Length - 2)
            }
        }

        if ($name -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') {
            Write-LaunchError "Invalid variable name on line ${lineNumber} in .env.local."
        }

        $loaded[$name] = $value
    }
} catch {
    Write-LaunchError "Could not read .env.local: $($_.Exception.Message)"
}

$missing = @()
foreach ($name in $requiredNames) {
    if (-not $loaded.ContainsKey($name) -or [string]::IsNullOrWhiteSpace([string]$loaded[$name])) {
        $missing += $name
    }
}

if ($missing.Count -gt 0) {
    Write-LaunchError ("backend\.env.local is incomplete. Missing or empty: " + ($missing -join ', '))
}

foreach ($name in $loaded.Keys) {
    Set-Item -Path "Env:$name" -Value ([string]$loaded[$name])
}

$adminNames = @('APP_ADMIN_USERNAME', 'APP_ADMIN_FULL_NAME', 'APP_ADMIN_EMAIL', 'APP_ADMIN_PASSWORD')
$adminComplete = $true
foreach ($name in $adminNames) {
    if (-not $loaded.ContainsKey($name) -or [string]::IsNullOrWhiteSpace([string]$loaded[$name])) {
        $adminComplete = $false
    }
}

Write-Host 'Loaded settings from backend\.env.local (values are not printed).'
if ($adminComplete) {
    Write-Host 'First-admin bootstrap variables are present. They are used only if no ADMIN exists yet.'
} else {
    Write-Host 'Optional APP_ADMIN_* variables are incomplete or omitted. An existing ADMIN is left unchanged.'
}
Write-Host 'Starting DefectFlow backend with Maven Wrapper (spring-boot:run)...'
Write-Host "Working directory: $backendDir"

$listeners = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
if ($listeners) {
    $pids = @($listeners.OwningProcess | Select-Object -Unique)
    Write-LaunchError @"
Port 8080 is already in use (PID: $($pids -join ', ')).

The backend is probably already running. Leave that process as is, or stop it first:

  Stop-Process -Id $($pids[0]) -ErrorAction SilentlyContinue

Then run .\start-backend.ps1 again. PostgreSQL is not the problem here.
"@
}

Set-Location -LiteralPath $backendDir

$mavenWrapper = Join-Path $backendDir 'mvnw.cmd'
if (-not (Test-Path -LiteralPath $mavenWrapper)) {
    Write-LaunchError "Maven Wrapper was not found: $mavenWrapper"
}

& $mavenWrapper spring-boot:run
$exitCode = $LASTEXITCODE
if ($null -eq $exitCode) {
    $exitCode = 0
}

if ($exitCode -ne 0) {
    if ($exitCode -eq -1) {
        Write-LaunchError @"
Maven stopped with exit code -1.

If you pressed Ctrl+C, that is expected: this window must stay open while the API runs.
If Spring already printed 'Started DefectFlowApplication', the API was up until the process ended.
A later start can then fail with 'Port 8080 was already in use' if a Java process is still listening.
"@
    }
    Write-LaunchError "Backend did not start. Maven exited with code $exitCode. Read the Spring/Maven error above (port in use, database, compile)."
}

exit $exitCode
