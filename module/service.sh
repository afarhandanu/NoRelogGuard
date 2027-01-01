#!/system/bin/sh
# NoRelog Guard v2.0 — Root companion & fallback shield for HyperOS 4 / Android 17.
# Works standalone or in combo with AppRetentionOS4 (LSPosed):
#   1. Merges protected packages from apps.txt AND AppRetentionOS4 whitelist.xml.
#   2. Applies per-app background/Doze/standby-bucket exemptions automatically.
#   3. Pins /proc/<pid>/oom_score_adj to -800 for main + child processes (pkg:*).
#   4. Unfreezes cgroup (/sys/fs/cgroup/uid_<uid>/cgroup.freeze) if frozen.
# Surgical: never drops caches and never kills other apps.

MODDIR=${0%/*}
APPS_FILE="$MODDIR/apps.txt"
TARGET_ADJ=-800
SLEEP_SEC=10
APPLIED_PKGS=" "

# Wait for boot to complete
until [ "$(getprop sys.boot_completed)" = "1" ]; do
  sleep 2
done

# Small extra delay so system services settle
sleep 5

find_ar_xml() {
  for f in /data/misc/*/prefs/com.afarhandanu.appretentionos4/whitelist.xml; do
    if [ -f "$f" ]; then
      echo "$f"
      return 0
    fi
  done
  return 1
}

collect_packages() {
  {
    if [ -f "$APPS_FILE" ]; then
      while IFS= read -r line || [ -n "$line" ]; do
        pkg=$(echo "$line" | tr -d ' \t\r')
        case "$pkg" in
          ""|\#*|*[!a-zA-Z0-9_.]*) continue ;;
        esac
        echo "$pkg"
      done < "$APPS_FILE"
    fi
    ar_xml=$(find_ar_xml 2>/dev/null)
    if [ -n "$ar_xml" ] && [ -f "$ar_xml" ]; then
      sed -n 's/.*<string>\([a-zA-Z0-9_.]*\)<\/string>.*/\1/p' "$ar_xml" 2>/dev/null
    fi
  } | sort -u
}

apply_exemptions_once() {
  pkg="$1"
  case "$APPLIED_PKGS" in
    *" $pkg "*) return 0 ;;
  esac
  cmd appops set "$pkg" RUN_IN_BACKGROUND allow >/dev/null 2>&1
  cmd appops set "$pkg" RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1
  am set-standby-bucket "$pkg" active >/dev/null 2>&1
  dumpsys deviceidle whitelist "+$pkg" >/dev/null 2>&1
  APPLIED_PKGS="${APPLIED_PKGS}${pkg} "
}

while true; do
  pkgs=$(collect_packages)
  if [ -n "$pkgs" ]; then
    # Snapshot running processes once per cycle (PID UID ARGS)
    ps_out=$(/system/bin/ps -A -o PID,UID,ARGS 2>/dev/null)
    for pkg in $pkgs; do
      apply_exemptions_once "$pkg"
      # Match exact package name and subprocesses (pkg:*)
      echo "$ps_out" | while read -r pid uid proc _rest; do
        case "$pid" in
          ""|*[!0-9]*) continue ;;
        esac
        case "$proc" in
          "$pkg"|"$pkg":*)
            adj_file="/proc/$pid/oom_score_adj"
            if [ -w "$adj_file" ]; then
              cur=$(cat "$adj_file" 2>/dev/null)
              if [ -n "$cur" ] && [ "$cur" -gt "$TARGET_ADJ" ] 2>/dev/null; then
                echo "$TARGET_ADJ" > "$adj_file" 2>/dev/null
              fi
            fi
            # Unfreeze cgroup if HyperOS/AOSP froze this UID
            case "$uid" in
              ""|*[!0-9]*) ;;
              *)
                if [ "$uid" -ge 10000 ] 2>/dev/null; then
                  frz="/sys/fs/cgroup/uid_${uid}/cgroup.freeze"
                  if [ -w "$frz" ]; then
                    fval=$(cat "$frz" 2>/dev/null)
                    [ "$fval" = "1" ] && echo 0 > "$frz" 2>/dev/null
                  fi
                fi
                ;;
            esac
            ;;
        esac
      done
    done
  fi
  sleep "$SLEEP_SEC"
done
