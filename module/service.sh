#!/system/bin/sh
# NoRelog Guard - pin oom_score_adj for protected apps.
# Surgical: only touches /proc/<pid>/oom_score_adj of packages in apps.txt.
# No cache dropping, no killing other apps.

MODDIR=${0%/*}
APPS_FILE="$MODDIR/apps.txt"

# Wait for boot to complete
until [ "$(getprop sys.boot_completed)" = "1" ]; do
  sleep 2
done

# Small extra delay so system services settle
sleep 5

while true; do
  if [ -f "$APPS_FILE" ]; then
    while IFS= read -r pkg || [ -n "$pkg" ]; do
      # Trim whitespace / CR
      pkg=$(echo "$pkg" | tr -d ' \t\r')
      # Skip blank lines and comments
      case "$pkg" in
        ""|\#*) continue ;;
      esac
      # Basic package name sanity check
      case "$pkg" in
        *[!a-zA-Z0-9_.]*) continue ;;
      esac
      for pid in $(pidof "$pkg" 2>/dev/null); do
        adj_file="/proc/$pid/oom_score_adj"
        [ -w "$adj_file" ] || continue
        cur=$(cat "$adj_file" 2>/dev/null)
        [ -n "$cur" ] || continue
        if [ "$cur" -gt -900 ] 2>/dev/null; then
          echo -900 > "$adj_file" 2>/dev/null
        fi
      done
    done < "$APPS_FILE"
  fi
  sleep 20
done
