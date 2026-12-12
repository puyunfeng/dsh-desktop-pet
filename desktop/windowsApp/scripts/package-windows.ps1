$ErrorActionPreference = "Stop"

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$AppRoot = Resolve-Path (Join-Path $ScriptDir "..")
$DesktopRoot = Resolve-Path (Join-Path $AppRoot "..")
$WorkspaceRoot = Resolve-Path (Join-Path $DesktopRoot "..")
$Version = if ($env:DSH_PET_VERSION) { $env:DSH_PET_VERSION } else { "1.0.0" }

$env:GRADLE_USER_HOME = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { Join-Path $WorkspaceRoot ".gradle-home" }
Push-Location $DesktopRoot
try {
    .\gradlew.bat :windowsApp:createDistributable --console=plain
} finally {
    Pop-Location
}

$AppDir = Get-ChildItem (Join-Path $AppRoot "build\compose\binaries\main\app") -Directory | Select-Object -First 1
if (-not $AppDir) { throw "Compose distributable output not found" }

$Out = Join-Path $DesktopRoot "dist\windows-x64"
New-Item -ItemType Directory -Force -Path $Out | Out-Null
$Archive = Join-Path $Out "DSH Desktop Pet.tar.gz"
if (Test-Path $Archive) { Remove-Item $Archive -Force }
tar -czf $Archive -C $AppDir.FullName .
$Hash = (Get-FileHash $Archive -Algorithm SHA256).Hash.ToLower()
Write-Output "version=$Version"
Write-Output "archive=$Archive"
Write-Output "sha256=$Hash"
