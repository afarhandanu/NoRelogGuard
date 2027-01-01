# NoRelog Guard v2.0

Keep selected apps alive in the background on rooted HyperOS 4 / Android 17 phones
(tested target: Poco X7 `malachite`, HyperOS `OS4.0.2.0` / Android 17, ZephyrSU / KernelSU).

Designed to work **standalone** or in **full combo with [AppRetentionOS4](https://github.com/afarhandanu/AppRetentionOS4)** (LSPosed).

## Why Combo with AppRetentionOS4?

On HyperOS 4 / Android 17, background apps are killed by multiple independent layers:
1. **`lmkd` (`lmkd:254`)** — native low-memory killer daemon. Note: `lmkd` uses its internal priority table updated by `system_server`'s `ProcessList.setOomAdj` over `/dev/socket/lmkd` (not just `/proc/<pid>/oom_score_adj`).
2. **HyperOS 4 UMMS (`umms_selfcheck`, `umms_pressure`) & Cleaners** — `ProcessKillerForUMMS`, `GameProcessKiller`, `ProcessMemoryCleaner`, `ProcessPowerCleaner`, `SystemPressureController`, `PowerKeeper`.
3. **AOSP Cached-App Freezer & Doze / Standby Buckets** — cgroup freeze, `CachedAppOptimizer`, background appops, Doze.

The combo covers **every layer** with **one shared whitelist**:
- **AppRetentionOS4 v1.2 (LSPosed)** hooks `system_server` + `PowerKeeper`: clamps `ProcessList.setOomAdj` to `-800` (so `lmkd` itself never kills the app), blocks `ProcessKillerForUMMS` / `GameProcessKiller` / `ProcessKiller` / HyperOS cleaners / AOSP freezer.
- **NoRelog Guard v2.0 (KernelSU/Magisk module + companion app)** runs as root:
  - Auto-merges packages from `apps.txt` **and** `AppRetentionOS4`'s `whitelist.xml`.
  - Applies `RUN_IN_BACKGROUND` / `RUN_ANY_IN_BACKGROUND` appops, standby bucket `active`, and Doze whitelist (`deviceidle whitelist +pkg`) automatically.
  - Pins `/proc/<pid>/oom_score_adj` to `-800` for main + child processes (`pkg:*`) as a kernel fallback.
  - Unfreezes `/sys/fs/cgroup/uid_<uid>/cgroup.freeze` if frozen.
  - Companion app syncs toggles two-way with `AppRetentionOS4` (takes effect in ~2s, no reboot needed).

## What's Fixed in v2.0
- Fixed `customize.sh` overwriting existing `apps.txt` on module update.
- Fixed `service.sh` missing child/subprocesses (`pkg:*`) and added cgroup unfreeze + auto-sync with `AppRetentionOS4`.
- Fixed companion app dark-theme contrast (black title on dark background) and Android 15–17 edge-to-edge status bar overlap.
- Added app icons, system app toggle, protected-first sorting, live daemon & AppRetentionOS4 combo status, and clean appops revert on toggle off.

## Install Order
1. Flash `no-relog-guard-module-v2.0.zip` in ZephyrSU / KernelSU / Magisk.
2. Install `AppRetentionOS4-v1.2.apk` and enable it in LSPosed (scope: **System Framework** + **PowerKeeper**).
3. Reboot once.
4. Open **NoRelog Guard** (grant root) or **AppRetentionOS4** and toggle the apps you want to protect — both layers stay in sync automatically.
