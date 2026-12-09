# Private development build only: run from a VS x64 Native Tools PowerShell.
# SDK_ROOT is the extracted discord_social_sdk directory, outside this repository.
# JAVA_HOME is a Windows JDK. No app ID or SDK binaries are committed.
param(
    [Parameter(Mandatory=$true)][string]$SdkRoot,
    [string]$Output = "$env:TEMP\PoleMusic-discord-rpc-test"
)
$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a Windows JDK.' }
if (-not (Get-Command cl.exe -ErrorAction SilentlyContinue)) { throw 'Run from a VS x64 Native Tools prompt.' }
$headers = Join-Path $SdkRoot 'include'
$implib = Join-Path $SdkRoot 'lib\release\discord_partner_sdk.lib'
$sdkdll = Join-Path $SdkRoot 'bin\release\discord_partner_sdk.dll'
$javaInclude = Join-Path $env:JAVA_HOME 'include'
foreach ($f in @((Join-Path $headers 'discordpp.h'), $implib, $sdkdll, (Join-Path $javaInclude 'jni.h'), (Join-Path $javaInclude 'win32\jni_md.h'))) {
    if (-not (Test-Path $f)) { throw "Missing required SDK or JDK file: $f" }
}
$src = $PSScriptRoot
New-Item -ItemType Directory -Force -Path $Output | Out-Null
$Output = (Resolve-Path $Output).Path
Push-Location $Output
try {
    & cl.exe /nologo /std:c++20 /EHsc /MD /O2 /LD /DPOLE_DISCORD_EXPORT "/I$headers" "/I$javaInclude" "/I$(Join-Path $javaInclude 'win32')" `
      (Join-Path $src 'pole_discord_bridge.cpp') (Join-Path $src 'jni_bridge.cpp') $implib /Fe:pole_discord_bridge.dll
    if ($LASTEXITCODE -ne 0) { throw "Native bridge build failed: $LASTEXITCODE" }
    Copy-Item $sdkdll .
    & cl.exe /nologo /std:c++20 /EHsc /MD /O2 (Join-Path $src 'smoke_test.cpp') pole_discord_bridge.lib /Fe:smoke.exe
    if ($LASTEXITCODE -ne 0) { throw "Smoke test build failed: $LASTEXITCODE" }
    & .\smoke.exe
    if ($LASTEXITCODE -ne 0) { throw "Smoke test failed: $LASTEXITCODE" }
    Write-Host 'Windows native local smoke test passed. This does not test Discord login or presence.'
} finally { Pop-Location }
