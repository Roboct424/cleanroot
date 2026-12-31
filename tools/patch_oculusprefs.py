#!/usr/bin/env python3
"""Patch a copy of Meta Horizon OS /system_ext/bin/oculuspreferences (488).

The binary's getuid() gate at 0x4c18 is:
    cbz w0, 0x4c30      ->  c0 00 00 34
We turn it into an unconditional branch:
    b   0x4c30          ->  18 00 00 14
The system binary is never modified; the patched copy lives in
/data/local/tmp/oculuspreferences_patched.

Usage (host):
    adb pull /system_ext/bin/oculuspreferences oprefs.bin
    python tools/patch_oculusprefs.py oprefs.bin oprefs_patched.bin
    adb push oprefs_patched.bin /data/local/tmp/oculuspreferences_patched
    adb shell chmod 755 /data/local/tmp/oculuspreferences_patched

Note: offset 0x4c18 is specific to build 488. The script refuses to patch if
the expected original bytes are not present. For a newer build, re-locate the
getuid branch in the disassembly and update PATCH_OFF/PATCH_OLD/PATCH_NEW in
OculusPrefs.kt as well.
"""
import hashlib
import sys

PATCH_OFF = 0x4C18
PATCH_OLD = bytes.fromhex("c0000034")
PATCH_NEW = bytes.fromhex("18000014")


def main() -> int:
    if len(sys.argv) != 3:
        print(__doc__)
        return 2
    src, dst = sys.argv[1], sys.argv[2]
    data = bytearray(open(src, "rb").read())
    if len(data) <= PATCH_OFF + 4:
        print("file too small:", len(data))
        return 1
    old = bytes(data[PATCH_OFF:PATCH_OFF + 4])
    if old == PATCH_NEW:
        print("already patched")
    elif old == PATCH_OLD:
        data[PATCH_OFF:PATCH_OFF + 4] = PATCH_NEW
        print("patched at", hex(PATCH_OFF))
    else:
        print("unexpected bytes at", hex(PATCH_OFF), old.hex(), "— build mismatch, refusing")
        return 1
    open(dst, "wb").write(data)
    print("sha256:", hashlib.sha256(data).hexdigest())
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
