# Starts the Zivara API (Spring Boot jar) with the settings in zivara-api.env next to this script.
# Run by the "Zivara API" scheduled task at boot; can also be run by hand for troubleshooting.
param([string]$Dir = $PSScriptRoot)
$ErrorActionPreference = 'Stop'

$envFile = Join-Path $Dir 'zivara-api.env'
$emptyArgs = @()
foreach ($line in Get-Content $envFile) {
    if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=(.*)$') {
        $value = $Matches[2].Trim().Trim('"')
        if ($value -eq '') {
            # Windows cannot hold an empty environment variable; pass it to Spring as --NAME= instead
            $emptyArgs += "--$($Matches[1])="
        } else {
            [Environment]::SetEnvironmentVariable($Matches[1], $value, 'Process')
        }
    }
}

$java = (Get-Content (Join-Path $Dir 'java-path.txt') -ErrorAction SilentlyContinue | Select-Object -First 1)
if (-not $java -or -not (Test-Path $java)) { $java = 'java' }

$logs = Join-Path $Dir 'logs'
New-Item -ItemType Directory -Force $logs | Out-Null

$javaArgs = @('-Xms256m', '-Xmx1024m', '-Dfile.encoding=UTF-8', '-jar', "`"$(Join-Path $Dir 'zivara-api.jar')`"", "--server.port=$env:PORT")
if ($env:APP_PUBLIC_URL) { $javaArgs += "--app.public-url=$env:APP_PUBLIC_URL" }
$javaArgs += $emptyArgs

# Start-Process keeps stdout/stderr in files (PowerShell 5.1 would turn JVM warnings on stderr into errors)
$p = Start-Process -FilePath $java -ArgumentList $javaArgs -WorkingDirectory $Dir -NoNewWindow -Wait -PassThru `
    -RedirectStandardOutput (Join-Path $logs 'console.log') -RedirectStandardError (Join-Path $logs 'console-error.log')
exit $p.ExitCode
