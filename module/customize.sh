#!/system/bin/sh
# NoRelog Guard installer customization

ui_print "- NoRelog Guard v1.0"
ui_print "- Pins oom_score_adj (-900) for apps in apps.txt"
ui_print "- Use the NoRelog Guard companion APK to add/remove apps"
ui_print "- No cache dropping, no killing other apps"

# Create apps.txt if missing (keep existing list on update)
if [ ! -f "$MODPATH/apps.txt" ]; then
  cat > "$MODPATH/apps.txt" <<'EOF'
# NoRelog Guard protected packages, one per line.
# Lines starting with # are ignored.
# Example:
# com.example.game
EOF
  ui_print "- Created empty apps.txt"
else
  ui_print "- Keeping existing apps.txt"
fi

set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/apps.txt" 0 0 0644

ui_print "- Companion app is embedded as a system app."
ui_print "- Done. Reboot, open NoRelog Guard, grant root,"
ui_print "  then toggle the apps you want to protect."
