# SPDX-License-Identifier: GPL-3.0-or-later
#
# Build capfix_clean for aarch64 Android with the project NDK (r27,
# 27.0.12077973) and produce:
#   capfix_clean        - stripped static aarch64 executable (deliverable)
#   capfix_clean.debug  - same build with symbols/debug info (crash analysis)
#
# The NDK clang on this machine can only create its temporary files inside the
# session workspace, so TMP/TEMP are pointed at .tmp next to this script.
# Usage:
#   powershell -NoProfile -ExecutionPolicy Bypass -File build.ps1
#   powershell -NoProfile -ExecutionPolicy Bypass -File build.ps1 -Ndk <ndk-dir>
param(
    [string]$Ndk = 'C:\Users\Admin\Downloads\Quest 3\analysis\toolchain\android-sdk\ndk\27.0.12077973',
    [string]$Api = '31',
    [switch]$KeepDebugOnly
)

$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$src  = Join-Path (Split-Path -Parent $here) 'cleanroom\capfix_clean.c'
$out  = Join-Path $here 'capfix_clean'
$dbg  = Join-Path $here 'capfix_clean.debug'
$tmp  = Join-Path $here '.tmp'

$binDir = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin'
$clang  = Join-Path $binDir ("aarch64-linux-android{0}-clang.cmd" -f $Api)
$strip  = Join-Path $binDir 'llvm-strip.exe'
if (-not (Test-Path $src))  { throw "source not found: $src" }
if (-not (Test-Path $clang)) { throw "NDK clang wrapper not found: $clang" }
if (-not (Test-Path $strip)) { throw "llvm-strip not found: $strip" }

New-Item -ItemType Directory -Force -Path $tmp | Out-Null
$oldTmp = $env:TMP
$oldTemp = $env:TEMP
$env:TMP = $tmp
$env:TEMP = $tmp
try {
    Write-Host "capfix build: $src"
    Write-Host "capfix build: clang $clang"
    & $clang -static -O2 -g -Wall -Wextra -Wno-unused-parameter -o $dbg $src
    if ($LASTEXITCODE -ne 0) { throw "clang failed (exit $LASTEXITCODE)" }

    # Strip a copy for delivery; keep the unstripped one for symbolised logs.
    Copy-Item -Force $dbg $out
    & $strip --strip-all $out
    if ($LASTEXITCODE -ne 0) { throw "llvm-strip failed (exit $LASTEXITCODE)" }
    if ($KeepDebugOnly) { Remove-Item -Force $out }
} finally {
    $env:TMP = $oldTmp
    $env:TEMP = $oldTemp
}

foreach ($f in @($out, $dbg)) {
    if (Test-Path $f) {
        $item = Get-Item $f
        $hash = (Get-FileHash -Algorithm SHA256 $f).Hash.ToLower()
        Write-Host ("capfix build: {0}  {1} bytes  sha256={2}" -f $item.Name, $item.Length, $hash)
    }
}
