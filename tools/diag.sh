#!/system/bin/sh
# Read-only diagnostics for Cleanroot / rootbeer / wide-root.
P=/data/local/tmp/oculuspreferences_patched
echo "=== root / caps ==="
su -c 'id | head -1; grep ^CapEff /proc/self/status; grep ^CapBnd /proc/self/status'
echo "=== daemon / clients ==="
ps -A -o PID,PPID,USER,ARGS | grep -E 'rb_daemon|rb_su|guard\.sh|rainbow|nometa' | grep -v grep
echo "=== socket ==="
grep rootbeer /proc/net/unix | head -5
echo "=== guard log tail ==="
tail -6 /data/local/tmp/rootbeer_guard.log 2>/dev/null
echo "=== app log tail ==="
su 10054 -c 'tail -12 /data/data/dev.roboct.cleanroot/files/cleanroot.log' 2>/dev/null
echo "=== navigator / prefs ==="
[ -x "$P" ] && su 10105 -c "$P --getc navigator_enabled; $P --getc display_evo_override" 2>/dev/null
echo "=== panel / LED ==="
getprop debug.oculus.panels_limit
getprop debug.oculus.forcePanelGeometry
cat /sys/class/leds/red/brightness 2>/dev/null
