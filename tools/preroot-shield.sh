#!/system/bin/sh
# Cleanroot pre-root shield — run ONCE from a PC over ADB (no root required).
# Usage: tools/preroot-shield.sh [serial]
#
# Effect: Meta apps are routed into a blackhole VPN; all other apps keep
# internet. OTA updater package is disabled where allowed; OTA URLs are set to
# localhost; always-on VPN keeps the shield up across reboots even if root is
# never obtained. Open Cleanroot once and accept the VPN consent dialog.
SERIAL="${1:-}"
ADB="${ADB:-adb}"
if [ -n "$SERIAL" ]; then ADB="$ADB -s $SERIAL"; fi
PKG=dev.roboct.cleanroot

$ADB shell "pm grant $PKG android.permission.WRITE_SECURE_SETTINGS" || true
$ADB shell "appops set $PKG ACTIVATE_VPN allow" || true
$ADB shell "settings put secure always_on_vpn_app $PKG"
$ADB shell "settings put secure always_on_vpn_lockdown 0"
$ADB shell "settings put global ota_update_server_url http://127.0.0.1/"
$ADB shell "settings put global ota_download_url http://127.0.0.1/"
for p in com.oculus.nux.ota com.oculus.bugreportuploader com.oculus.bugreportservice com.oculus.ovrmonitormetricsservice; do
    $ADB shell "pm disable-user --user 0 $p" || true
done
# com.oculus.updater is a protected package on 488 (pm disable-user fails);
# the VPN allowlist + localhost OTA URLs block it instead.
$ADB shell "pm disable-user --user 0 com.oculus.updater" || true
$ADB shell "am start -n $PKG/$PKG.am.MainActivity --ez enable_shield true" || true
echo "Shield settings applied. Accept the VPN dialog in Cleanroot if shown."
echo "Verify: adb shell settings get secure always_on_vpn_app; adb shell dumpsys connectivity | grep -i vpn"
