#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Cleanroot clean-room rainbow LED cycler (own implementation).
# No upstream rainbow.sh text/logic was copied.  It walks a 24-step RGB
# sweep and writes the three Quest 3 LED brightness nodes; the marker file
# stops the loop.  Runs as root via the trusted Cleanroot root shell.
LEDS=/sys/class/leds
STOP=/dev/.cleanroot_rainbow_stop
PIDFILE=/data/local/tmp/.cleanroot_rainbow.pid

echo $$ > "$PIDFILE"
trap 'rm -f "$PIDFILE"' EXIT HUP INT TERM

while [ ! -e "$STOP" ]; do
    for rgb in \
        "255 0 0" "255 60 0" "255 120 0" "255 180 0" "255 240 0" "255 255 0" \
        "180 255 0" "120 255 0" "60 255 0" "0 255 0" "0 255 60" "0 255 120" \
        "0 255 180" "0 255 240" "0 255 255" "0 180 255" "0 120 255" "0 60 255" \
        "0 0 255" "60 0 255" "120 0 255" "180 0 255" "255 0 255" "255 0 180"; do
        set -- $rgb
        echo "$1" > "$LEDS/red/brightness" 2>/dev/null
        echo "$2" > "$LEDS/green/brightness" 2>/dev/null
        echo "$3" > "$LEDS/blue/brightness" 2>/dev/null
        [ -e "$STOP" ] && break
        sleep 0.15
    done
done
rm -f "$PIDFILE"
