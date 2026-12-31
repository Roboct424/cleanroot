#!/system/bin/sh
# Apply Old Dock on build 488 (device-side, run as root/shell with su).
# The real switch is VrShell's Gatekeeper cache, not navigator_enabled.
P=/data/local/tmp/oculuspreferences_patched
F=/data/user/0/com.oculus.vrshell/files/deviceconfig_cache_v2.txt
if [ ! -x "$P" ]; then echo "missing $P (see tools/patch_oculusprefs.py)"; exit 1; fi
su 10105 -c "sed -i '/is_navigator_enabled/s/,true\$/,false/' $F; $P --setc display_evo_override 0"
su 10105 -c "$P --getc display_evo_override"
su 1000 -c 'am force-stop com.oculus.vrshell'
echo "Old Dock requested; check: su 10105 -c '$P --getc navigator_enabled' -> false"
