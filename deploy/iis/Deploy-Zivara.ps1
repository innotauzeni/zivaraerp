#Requires -RunAsAdministrator
<#
  Deploys Zivara to the local IIS.

  Before running, build both parts (from the project folder):
      .\mvnw -o resources:resources compiler:compile@default-compile jar:jar spring-boot:repackage@repackage
      cd frontend; npx ng build; cd ..

  Then, in PowerShell opened "as Administrator":
      powershell -ExecutionPolicy Bypass -File .\deploy\iis\Deploy-Zivara.ps1

  Result:
    - IIS site "Zivara" on http://localhost:8095 (Angular app; /api and /files proxied to the API)
    - API (Spring Boot) in C:\Zivara\api on http://localhost:8096, started at boot by the "Zivara API" scheduled task
  Re-run the script to update after a new build. Undo with Remove-Zivara.ps1.
  Requirements: IIS with URL Rewrite + Application Request Routing, Java, and MySQL (Laragon) running.
#>
param(
    [int]$SitePort = 8095,
    [int]$ApiPort = 8096,
    [string]$SiteName = 'Zivara',
    [string]$SitePath = 'C:\inetpub\zivara',
    [string]$ApiPath = 'C:\Zivara\api'
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$appcmd = Join-Path $env:windir 'System32\inetsrv\appcmd.exe'
$taskName = 'Zivara API'
$siteUrl = "http://localhost:$SitePort"
function Step($t) { Write-Host "`n==> $t" -ForegroundColor Cyan }

# ---------------------------------------------------------------- checks
Step 'Checking prerequisites'
$dist = Join-Path $repo 'frontend\dist\frontend\browser'
if (-not (Test-Path (Join-Path $dist 'index.html'))) { throw "Frontend build not found in $dist. Run: cd frontend; npx ng build" }
$jar = Get-ChildItem (Join-Path $repo 'target') -Filter 'elearning-*.jar' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) { throw 'API jar not found in target\. Build it first (see the top of this script).' }
if (-not (Test-Path $appcmd)) { throw 'IIS is not installed (appcmd.exe missing).' }
if (-not (Test-Path (Join-Path $env:windir 'System32\inetsrv\rewrite.dll'))) { throw 'IIS URL Rewrite module is not installed.' }
if (-not (Test-Path (Join-Path $env:ProgramFiles 'IIS\Application Request Routing'))) { throw 'IIS Application Request Routing (ARR) is not installed.' }
$java = if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { (Get-Command java -ErrorAction Stop).Source }
foreach ($p in @($SitePort, $ApiPort)) {
    $busy = Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue
    if ($busy) {
        $owner = Get-CimInstance Win32_Process -Filter "ProcessId=$($busy[0].OwningProcess)" -ErrorAction SilentlyContinue
        $isOurs = ($p -eq $ApiPort -and $owner.CommandLine -like '*zivara-api.jar*')
        $isOurSite = ($p -eq $SitePort -and ((& $appcmd list site /name:$SiteName) -match ":$SitePort"))
        if (-not ($isOurs -or $isOurSite)) { throw "Port $p is already in use (PID $($busy[0].OwningProcess)). Re-run with -SitePort / -ApiPort." }
    }
}
Write-Host "  jar:  $($jar.Name)"; Write-Host "  java: $java"

# ---------------------------------------------------------------- ARR proxy
Step 'Enabling the ARR reverse proxy'
& $appcmd set config -section:system.webServer/proxy /enabled:"True" /preserveHostHeader:"True" /timeout:"00:05:00" /commit:apphost | Out-Null

Step 'Enabling WebSockets (live classes)'
$ws = Get-WindowsOptionalFeature -Online -FeatureName IIS-WebSockets -ErrorAction SilentlyContinue
if ($ws -and $ws.State -ne 'Enabled') { Enable-WindowsOptionalFeature -Online -FeatureName IIS-WebSockets -All -NoRestart | Out-Null; Write-Host '  IIS WebSocket Protocol installed' }
elseif (-not $ws) { Write-Warning 'Could not check the IIS WebSocket feature; live classes need it (Windows features > IIS > Application Development > WebSocket Protocol).' }

# ---------------------------------------------------------------- API
Step "Installing the API in $ApiPath"
if (Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue) { Stop-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue }
$running = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like '*zivara-api.jar*' }
foreach ($r in $running) { Stop-Process -Id $r.ProcessId -Force -ErrorAction SilentlyContinue }
# wait until the old task instance has really ended; otherwise Windows ignores the new start (one instance at a time)
for ($i = 0; $i -lt 20; $i++) {
    $t = Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
    $alive = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like '*zivara-api.jar*' }
    if ((-not $t -or $t.State -ne 'Running') -and -not $alive) { break }
    Start-Sleep -Seconds 1
}
New-Item -ItemType Directory -Force $ApiPath, (Join-Path $ApiPath 'logs') | Out-Null
Copy-Item $jar.FullName (Join-Path $ApiPath 'zivara-api.jar') -Force
Copy-Item (Join-Path $PSScriptRoot 'start-api.ps1') $ApiPath -Force
[IO.File]::WriteAllText((Join-Path $ApiPath 'java-path.txt'), $java)

# settings = the project's .env, with deployment-specific values replaced
$override = 'PORT|APP_CORS_ORIGINS|PAYMENT_RETURN_URL|PAYMENT_RESULT_URL|STORAGE_DIR|LOGGING_FILE_NAME|APP_PUBLIC_URL|ADMIN_BOOTSTRAP_ENABLED'
$lines = @(Get-Content (Join-Path $repo '.env') | Where-Object { $_ -notmatch "^\s*($override)\s*=" })
$lines += @(
    '', '# --- set by Deploy-Zivara.ps1 ---',
    "PORT=$ApiPort",
    "APP_CORS_ORIGINS=$siteUrl",
    "APP_PUBLIC_URL=$siteUrl",
    "PAYMENT_RETURN_URL=$siteUrl/checkout/return",
    "PAYMENT_RESULT_URL=$siteUrl/api/payments/paynow/result",
    "STORAGE_DIR=$(Join-Path $repo 'uploads')",
    "LOGGING_FILE_NAME=$(Join-Path $ApiPath 'logs\zivara-api.log')",
    'ADMIN_BOOTSTRAP_ENABLED=false'
)
[IO.File]::WriteAllLines((Join-Path $ApiPath 'zivara-api.env'), [string[]]$lines)
# the settings file holds the DB password and JWT secret: Administrators and SYSTEM only
icacls $ApiPath /inheritance:r /grant:r '*S-1-5-32-544:(OI)(CI)F' '*S-1-5-18:(OI)(CI)F' | Out-Null

Step "Registering the '$taskName' scheduled task (starts at boot, restarts on failure)"
$action = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$ApiPath\start-api.ps1`"" -WorkingDirectory $ApiPath
$trigger = New-ScheduledTaskTrigger -AtStartup
$principal = New-ScheduledTaskPrincipal -UserId 'SYSTEM' -LogonType ServiceAccount -RunLevel Highest
$settings = New-ScheduledTaskSettingsSet -RestartCount 10 -RestartInterval (New-TimeSpan -Minutes 1) -ExecutionTimeLimit ([TimeSpan]::Zero) `
    -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable -MultipleInstances IgnoreNew
Register-ScheduledTask -TaskName $taskName -Action $action -Trigger $trigger -Principal $principal -Settings $settings `
    -Description 'Zivara e-learning API (Spring Boot) behind IIS' -Force | Out-Null
Start-ScheduledTask -TaskName $taskName

# ---------------------------------------------------------------- site
Step "Publishing the web app to $SitePath"
New-Item -ItemType Directory -Force $SitePath | Out-Null
robocopy $dist $SitePath /MIR /NFL /NDL /NJH /NJS /NP | Out-Null
if ($LASTEXITCODE -ge 8) { throw "Copying the web app failed (robocopy exit $LASTEXITCODE)" }
$config = (Get-Content (Join-Path $PSScriptRoot 'web.config') -Raw).Replace('__API__', "http://localhost:$ApiPort")
[IO.File]::WriteAllText((Join-Path $SitePath 'web.config'), $config)
icacls $SitePath /grant '*S-1-5-32-568:(OI)(CI)RX' '*S-1-5-17:(OI)(CI)RX' | Out-Null   # IIS_IUSRS, IUSR

Step "Configuring IIS site '$SiteName' on port $SitePort"
if (-not ((& $appcmd list apppool /name:$SiteName) -match $SiteName)) {
    & $appcmd add apppool /name:$SiteName /managedRuntimeVersion:"" /managedPipelineMode:Integrated | Out-Null
}
if ((& $appcmd list site /name:$SiteName) -match $SiteName) {
    & $appcmd set vdir "$SiteName/" /physicalPath:$SitePath | Out-Null
    & $appcmd set site /site.name:$SiteName /bindings:"http/*:${SitePort}:" | Out-Null
} else {
    & $appcmd add site /name:$SiteName /physicalPath:$SitePath /bindings:"http/*:${SitePort}:" | Out-Null
}
& $appcmd set app "$SiteName/" /applicationPool:$SiteName | Out-Null
& $appcmd start apppool /apppool.name:$SiteName 2>$null | Out-Null
& $appcmd start site /site.name:$SiteName 2>$null | Out-Null

# ---------------------------------------------------------------- health check
Step 'Waiting for the API to start (usually 30-60 seconds, up to 3 minutes)'
$ok = $false
$started = Get-Date
for ($i = 0; $i -lt 90; $i++) {
    try {
        $r = Invoke-WebRequest "$siteUrl/api/categories" -UseBasicParsing -TimeoutSec 5
        if ($r.StatusCode -eq 200) { $ok = $true; break }
    } catch { Start-Sleep -Seconds 2 }
    $secs = [int]((Get-Date) - $started).TotalSeconds
    Write-Host -NoNewline "`r  $secs s..."
    # the task was not started (or the API stopped): start it again
    if ($i -in 10, 30, 50) {
        $alive = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like '*zivara-api.jar*' }
        if (-not $alive) { Write-Host "`n  API process not running - starting the task again"; Start-ScheduledTask -TaskName $taskName }
    }
}
Write-Host ""
if ($ok) {
    Write-Host "`nZivara is live: $siteUrl" -ForegroundColor Green
    Write-Host "API docs:        $siteUrl/swagger-ui/index.html"
} else {
    Write-Warning "The site is set up but the API did not answer yet. Check $ApiPath\logs\console.log (is MySQL running?)."
}
