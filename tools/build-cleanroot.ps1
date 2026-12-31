# SPDX-License-Identifier: GPL-3.0-or-later
#
# Rebuild the rootd asset from cleanroom/cleanroot.c (v0.8.4 allowlist policy).
# Same NDK/static command as previous releases; app/build.gradle.kts verifies
# the resulting SHA-256 before packaging.
param(
    [string]$Ndk = 'C:\Users\Admin\Downloads\Quest 3\analysis\toolchain\android-sdk\ndk\27.0.12077973'
)

$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$src  = Join-Path (Split-Path -Parent $here) 'cleanroom\cleanroot.c'
$out  = Join-Path (Split-Path -Parent $here) 'app\src\main\assets\cleanroom\cleanroot'
$tmp  = Join-Path (Split-Path -Parent $here) 'app\build\tmp\rootd-build'
$clang = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android34-clang.cmd'
if (-not (Test-Path $src))   { throw "source not found: $src" }
if (-not (Test-Path $clang)) { throw "NDK clang not found: $clang" }
New-Item -ItemType Directory -Force -Path $tmp | Out-Null
$oldTmp = $env:TMP; $oldTemp = $env:TEMP
$env:TMP = $tmp; $env:TEMP = $tmp
try {
    & $clang -static -O2 -Wall -Wextra -pthread -o $out $src
    if ($LASTEXITCODE -ne 0) { throw "cleanroot clang failed (exit $LASTEXITCODE)" }
    $h = (Get-FileHash $out -Algorithm SHA256).Hash.ToLower()
    Write-Host "cleanroot: $out ($((Get-Item $out).Length) bytes) sha256=$h"
    Write-Host "Update expectedCleanrootSha256 in app/build.gradle.kts after an intentional rebuild."
} finally {
    $env:TMP = $oldTmp; $env:TEMP = $oldTemp
}
