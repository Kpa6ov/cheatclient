# Installs the built cheatclient jar safely.
#   .\install.ps1            - close the game, copy the jar, verify it
#   .\install.ps1 -NoKill    - copy only (the game must not be running)
param(
    [string]$Jar = "build\libs\cheatclient-1.0.0.jar",
    [string]$Target = "C:\Users\wwwKp\AppData\Roaming\ModrinthApp\profiles\Fabric 1.21.11\mods\cheatclient-1.0.0.jar",
    [switch]$NoKill
)

$ErrorActionPreference = "Stop"

function Get-MinecraftProcesses {
    # The lab server also runs on java, so it must not be caught here.
    Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" |
        Where-Object {
            $_.CommandLine -and
            $_.CommandLine -match 'ModrinthApp|minecraft|fabric' -and
            $_.CommandLine -notmatch 'paper\.jar|server\.jar|anticheat-lab'
        }
}

$game = Get-MinecraftProcesses
if ($game -and -not $NoKill) {
    foreach ($process in $game) {
        Write-Host "closing Minecraft (PID $($process.ProcessId))"
        Stop-Process -Id $process.ProcessId -Force -ErrorAction SilentlyContinue
    }
    for ($i = 0; $i -lt 20; $i++) {
        Start-Sleep -Milliseconds 500
        if (-not (Get-MinecraftProcesses)) { break }
    }
    if (Get-MinecraftProcesses) {
        throw "Minecraft still running; jar not replaced"
    }
} elseif ($game) {
    throw "Minecraft is running (PID $($game.ProcessId)); close it or drop -NoKill"
}

if (-not (Test-Path $Jar)) {
    throw "build not found: $Jar"
}

Copy-Item $Jar $Target -Force

# A truncated copy is the usual cause of "invalid LOC header" later on.
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead($Target)
$entries = $zip.Entries.Count
$zip.Dispose()

$item = Get-Item $Target
Write-Host "installed $($item.Length) bytes, $entries entries, $($item.LastWriteTime)"
Write-Host "start the game"
