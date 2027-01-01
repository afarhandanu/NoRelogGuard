#!/system/bin/sh
# NoRelog Guard v2.0 installer customization

ui_print "- NoRelog Guard v2.0"
ui_print "- Root shield + AppRetentionOS4 combo sync"
ui_print "- Pins oom_score_adj (-800), unfreezes cgroups & applies exemptions"
ui_print "- No cache dropping, no killing other apps"

# Preserve existing apps.txt on module upgrade
OLD_APPS="/data/adb/modules/no_relog_guard/apps.txt"
if [ -f "$OLD_APPS" ]; then
  cp -f "$OLD_APPS" "$MODPATH/apps.txt"
  ui_print "- Preserved existing apps.txt"
elif [ ! -f "$MODPATH/apps.txt" ]; then
  cat > "$MODPATH/apps.txt" <<'EOF'
# NoRelog Guard protected packages, one per line.
# Lines starting with # are ignored.
# Example:
# com.example.game
EOF
  ui_print "- Created empty apps.txt"
fi

set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/apps.txt" 0 0 0644

# Install companion APK to /data/app (not /system/app) so KernelSU/SuSFS
# umount modules cannot hide the APK from its own process.
if [ -f "$MODPATH/NoRelogGuard.apk" ]; then
  ui_print "- Installing companion app to /data/app..."
  pm install -r -d "$MODPATH/NoRelogGuard.apk" >/dev/null 2>&1 \
    && ui_print "- Companion app installed" \
    || ui_print "- Note: install no-relog-guard-app-v2.0.apk manually if needed"
  rm -f "$MODPATH/NoRelogGuard.apk"
fi

ui_print "- Works standalone or synced with AppRetentionOS4 (LSPosed)."
ui_print "- Done. Reboot, open NoRelog Guard, grant root, and toggle apps."
