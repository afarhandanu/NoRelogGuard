# NoRelog Guard

Keep selected apps alive in the background on rooted HyperOS/MIUI phones
(tested target: Poco X7, HyperOS 4 / Android 17, ZephyrSU / KernelSU-family).

Two parts:

1. **Module zip** (`no-relog-guard-module-v1.0.zip`) — KernelSU/Magisk module.
   A tiny `service.sh` loop reads `/data/adb/modules/no_relog_guard/apps.txt`
   every 20 seconds and pins `oom_score_adj` to `-900` for every running
   process of the listed packages, so the low-memory killer (LMK) does not
   kill them when you switch apps. Surgical: no cache dropping, no killing
   other apps.
2. **Companion APK** (`no-relog-guard-app-v1.0.apk`) — lists launchable apps
   with a search box and a toggle per app. Toggling writes `apps.txt` via
   root and applies per-app exemptions:
   `RUN_IN_BACKGROUND` / `RUN_ANY_IN_BACKGROUND` appops allow,
   standby bucket `active`, and Doze whitelist (`deviceidle whitelist +pkg`).
   Toggling off removes the Doze whitelist entry.

## Install order

1. Flash `no-relog-guard-module-v1.0.zip` in ZephyrSU (or KernelSU/Magisk).
2. Reboot.
3. Install `no-relog-guard-app-v1.0.apk`.
4. Open NoRelog Guard, grant root when ZephyrSU asks.
5. Toggle the app you want to protect (e.g. XXL Woofia).

Also keep the usual HyperOS settings for that app: lock it in Recents,
Autostart on, Battery saver = No restrictions.

## How it works

- `module/service.sh` waits for `sys.boot_completed`, then loops every 20s:
  for each package in `apps.txt` (blank lines and `#` comments ignored),
  for each PID from `pidof`, if `/proc/<pid>/oom_score_adj` is greater
  than `-900`, write `-900`.
- The companion app edits `apps.txt` through `su` (temp file + `mv`,
  `chmod 644`) so you can add/remove apps any time without reflashing.

## Caveat

The oom pin stops LMK from killing the app, but HyperOS may still
*freeze* it (cached-app freezer). Freezing pauses CPU/network; on return
the app usually resumes instead of cold-starting/relogging, but a frozen
game session can still drop its connection. If relog persists, also try
disabling the freezer globally
(`settings put global cached_apps_freezer disabled` + reboot) or keep the
game in a floating window / split screen.

## Remove

1. Toggle all apps off in the companion app (removes Doze whitelist).
2. Uninstall the companion APK.
3. Remove the NoRelog Guard module in ZephyrSU and reboot.

## Build

GitHub Actions (`.github/workflows/build.yml`) builds both files on push:
JDK 17 + Android platform 34 / build-tools 34, manual
`aapt2`/`javac`/`d8`/`zipalign`/`apksigner` via `build-apk.sh`
(debug keystore generated in CI), module zipped from `module/`.
Artifacts are uploaded on every run; pushing a `v*` tag also creates a
GitHub Release with both files.

Package: `id.akutifosi.norelogguard`, minSdk 26, targetSdk 34.
Module id: `no_relog_guard`.
