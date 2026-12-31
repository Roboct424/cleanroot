#!/system/bin/sh
# Set ro.build.type via cleanroot's Magisk resetprop helper (direct property
# area write; property_service would deny it), then restart zygote so new
# VR/Settings processes pick up the spoof.
# Usage: buildtype.sh userdebug|user
v="$1"
case "$v" in
  user|userdebug) ;;
  *) echo "bad build type: $v"; exit 2 ;;
esac
H=/data/local/tmp/cleanroom-root/prop.sh
if [ ! -x "$H" ]; then echo "prop.sh missing"; exit 1; fi
sh "$H" ro.build.type "$v" || { echo "resetprop failed"; exit 1; }
echo "ro.build.type=$(getprop ro.build.type)"
( sleep 2; su 1000 -c 'setprop ctl.restart zygote' 2>/dev/null || kill -9 $(pidof zygote64) $(pidof zygote) 2>/dev/null ) </dev/null >/dev/null 2>&1 3>&- 4>&- 5>&- 6>&- 7>&- 8>&- 9>&- &
exit 0
