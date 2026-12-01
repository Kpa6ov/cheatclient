# Publishes the built jar to the update channel and pushes it.
#   .\publish.ps1                 - publish the current mod_version
#   .\publish.ps1 -Bump 0.1.1     - set a new version first, then publish
#   .\publish.ps1 -NoPush         - prepare dist/ and commit locally only
param(
    [string]$Bump = "",
    [string]$Notes = "",
    [switch]$NoPush
)

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
$rawBase = "https://raw.githubusercontent.com/Kpa6ov/cheatclient/main/dist"

if ($Bump) {
    $props = Get-Content "$root\gradle.properties"
    $props = $props | ForEach-Object {
        if ($_ -match '^\s*mod_version\s*=') { "mod_version=$Bump" } else { $_ }
    }
    Set-Content "$root\gradle.properties" $props -Encoding UTF8
    Write-Host "version -> $Bump"
}

$version = (Get-Content "$root\gradle.properties" |
    Where-Object { $_ -match '^\s*mod_version\s*=' }) -replace '^\s*mod_version\s*=\s*', ''
$version = $version.Trim()
if (-not $version) { throw "mod_version is not set in gradle.properties" }

& "$root\gradlew.bat" build --console=plain | Select-String -Pattern 'BUILD' | ForEach-Object { $_.Line }

$jar = Join-Path $root "build\libs\cheatclient-$version.jar"
if (-not (Test-Path $jar)) { throw "jar not found: $jar" }

$dist = Join-Path $root "dist"
New-Item -ItemType Directory -Force -Path $dist | Out-Null
$target = Join-Path $dist "cheatclient-$version.jar"
Copy-Item $jar $target -Force

$hash = (Get-FileHash $target -Algorithm SHA256).Hash.ToLower()
$manifest = [ordered]@{
    version = $version
    url     = "$rawBase/cheatclient-$version.jar"
    sha256  = $hash
    notes   = $Notes
    built   = (Get-Date).ToString("yyyy-MM-dd HH:mm")
} | ConvertTo-Json
Set-Content (Join-Path $dist "latest.json") $manifest -Encoding UTF8

# Old builds only bloat the repository, the updater always takes latest.json.
Get-ChildItem $dist -Filter "cheatclient-*.jar" |
    Where-Object { $_.Name -ne "cheatclient-$version.jar" } |
    Remove-Item -Force

Write-Host "published $version ($([math]::Round((Get-Item $target).Length / 1kb)) KB, sha $($hash.Substring(0, 12)))"

git -C $root add dist gradle.properties
git -C $root commit -m "Release $version" | Out-Null
if (-not $NoPush) {
    git -C $root push origin main
    Write-Host "pushed"
}
