#!/system/bin/sh
# Device-side helper for the patched oculuspreferences copy (build 488).
# Usage: sh oprefs.sh <uid> <set|setc|get|getc> <key> [value]
#   uid 1000  (system) : use --set for controller keys
#   uid 10105 (VrShell): use --setc for display_evo_override
P=/data/local/tmp/oculuspreferences_patched
if [ ! -x "$P" ]; then echo "missing $P (see tools/patch_oculusprefs.py)"; exit 1; fi
UID_ARG="$1"; ACT="$2"; KEY="$3"; VAL="$4"
case "$ACT" in
  set|setc)
    if [ -z "$VAL" ]; then echo "usage: oprefs.sh <uid> set|setc <key> <value>"; exit 2; fi
    su "$UID_ARG" -c "$P --$ACT $KEY $VAL"
    ;;
  get|getc)
    su "$UID_ARG" -c "$P --$ACT $KEY"
    ;;
  *) echo "usage: oprefs.sh <uid> <set|setc|get|getc> <key> [value]"; exit 2 ;;
esac
