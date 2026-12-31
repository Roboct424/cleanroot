#!/system/bin/sh
# Set a property through Magisk resetprop (GPL-3.0), bypassing property_service.
# usage: prop.sh NAME VALUE [persist]
cd /data/local/tmp/cleanroom-root || exit 1
[ -x ./resetprop ] || { echo "resetprop missing"; exit 1; }
for f in /dev/__properties__/*; do chmod 644 "$f" 2>/dev/null; done
if [ "$3" = "persist" ]; then
  ./resetprop -n -p "$1" "$2"
else
  ./resetprop -n "$1" "$2"
fi
rc=$?
for f in /dev/__properties__/*; do chmod 444 "$f" 2>/dev/null; done
exit $rc
