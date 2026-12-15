# Publishes the built jar to the update channel and pushes it.
#   .\publish.ps1                        - publish the current mod_version
#   .\publish.ps1 -Bump 1.0.3            - set a new version first, then publish
#   .\publish.ps1 -Changes "a","b"       - explicit change lines for the manifest
#   .\publish.ps1 -NoPush                - prepare dist/ and commit locally only
param(
    [string]$Bump = "",
    [string[]]$Changes = @(),
    [string]$ChangesFile = "",
    [string]$Notes = "",
    [switch]$NoPush
)

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
$rawBase = "https://raw.githubusercontent.com/Kpa6ov/cheatclient/main/dist"

# powershell -File flattens arrays into one string, so a file is the reliable way
# to pass a multi-line change list from the command line.
if ($ChangesFile -and (Test-Path $ChangesFile)) {
    # Windows PowerShell reads UTF-8 files as ANSI without this and mangles text.
    $Changes = @(Get-Content $ChangesFile -Encoding UTF8 | Where-Object { $_.Trim() })
}

if ($Bump) {
    $props = Get-Content "$root\gradle.properties"
    $props = $props | ForEach-Object {
        if ($_ -match '^\s*mod_version\s*=') { "mod_version=$Bump" } else { $_ }
    }
    [System.IO.File]::WriteAllText("$root\gradle.properties", ($props -join "`n"),
        (New-Object System.Text.UTF8Encoding($false)))
    Write-Host "version -> $Bump"
}

$version = (Get-Content "$root\gradle.properties" |
    Where-Object { $_ -match '^\s*mod_version\s*=' }) -replace '^\s*mod_version\s*=\s*', ''
$version = $version.Trim()
if (-not $version) { throw "mod_version is not set in gradle.properties" }

& "$root\gradlew.bat" build --console=plain | Select-String -Pattern 'BUILD' | ForEach-Object { $_.Line }

if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }
$jar = Join-Path $root "build\libs\cheatclient-$version.jar"
if (-not (Test-Path $jar)) { throw "jar not found: $jar" }

$dist = Join-Path $root "dist"
New-Item -ItemType Directory -Force -Path $dist | Out-Null
$target = Join-Path $dist "cheatclient-$version.jar"
Copy-Item $jar $target -Force

$hash = (Get-FileHash $target -Algorithm SHA256).Hash.ToLower()

if (-not $Changes) {
    # Everything since the previous release commit becomes the change list.
    $lastRelease = (git -C $root log --grep "^Release " -n 1 --format=%H) 2>$null
    $range = if ($lastRelease) { "$lastRelease..HEAD" } else { "-20" }
    $Changes = @(git -C $root log --no-merges --format=%s $range 2>$null |
        Where-Object { $_ -and $_ -notmatch '^Release |^DEVLOG' } | Select-Object -First 12)
}
if (-not $Changes) { $Changes = @("Обновление $version") }

$manifest = [ordered]@{
    version = $version
    url     = "$rawBase/cheatclient-$version.jar"
    sha256  = $hash
    notes   = $Notes
    changes = @($Changes)
    built   = (Get-Date).ToString("yyyy-MM-dd HH:mm")
} | ConvertTo-Json -Depth 4

# No BOM: Gson and ConvertFrom-Json both choke on it.
[System.IO.File]::WriteAllText((Join-Path $dist "latest.json"), $manifest,
    (New-Object System.Text.UTF8Encoding($false)))

# Old builds only bloat the repository, the updater always takes latest.json.
Get-ChildItem $dist -Filter "cheatclient-*.jar" |
    Where-Object { $_.Name -ne "cheatclient-$version.jar" } |
    Remove-Item -Force

Write-Host "published $version ($([math]::Round((Get-Item $target).Length / 1kb)) KB, sha $($hash.Substring(0, 12)))"
$Changes | ForEach-Object { Write-Host "  - $_" }

# Changelog history, so a client two versions behind sees everything it missed.
$historyPath = Join-Path $dist "changelog.json"
$history = @()
if (Test-Path $historyPath) {
    try {
        $history = @(Get-Content $historyPath -Raw -Encoding UTF8 | ConvertFrom-Json | ForEach-Object { $_ })
    } catch {
        $history = @()
    }
}
$history = @([pscustomobject]@{ version = $version; changes = @($Changes) }) + @($history | Where-Object { $_.version -ne $version })
$history = @($history | Select-Object -First 20)
[System.IO.File]::WriteAllText($historyPath, (ConvertTo-Json -InputObject @($history) -Depth 10),
    (New-Object System.Text.UTF8Encoding($false)))

git -C $root add dist gradle.properties
git -C $root commit -m "Release $version" | Out-Null
if (-not $NoPush) {
    git -C $root push origin main
    Write-Host "pushed"
}
