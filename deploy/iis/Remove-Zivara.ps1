#Requires -RunAsAdministrator
# Removes the IIS deployment made by Deploy-Zivara.ps1 (site, app pool, scheduled task). Add -DeleteFiles to also delete the folders.
param(
    [string]$SiteName = 'Zivara',
    [string]$SitePath = 'C:\inetpub\zivara',
    [string]$ApiPath = 'C:\Zivara\api',
    [switch]$DeleteFiles
)
$appcmd = Join-Path $env:windir 'System32\inetsrv\appcmd.exe'
if (Get-ScheduledTask -TaskName 'Zivara API' -ErrorAction SilentlyContinue) {
    Stop-ScheduledTask -TaskName 'Zivara API' -ErrorAction SilentlyContinue
    Unregister-ScheduledTask -TaskName 'Zivara API' -Confirm:$false
}
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like '*zivara-api.jar*' } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
if ((& $appcmd list site /name:$SiteName) -match $SiteName) { & $appcmd delete site /site.name:$SiteName | Out-Null }
if ((& $appcmd list apppool /name:$SiteName) -match $SiteName) { & $appcmd delete apppool /apppool.name:$SiteName | Out-Null }
if ($DeleteFiles) {
    Remove-Item -Recurse -Force $SitePath -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $ApiPath -ErrorAction SilentlyContinue
}
Write-Host 'Zivara IIS deployment removed.' -ForegroundColor Green
