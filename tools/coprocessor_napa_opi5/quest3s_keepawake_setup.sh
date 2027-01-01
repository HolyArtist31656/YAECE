#!/bin/sh
# Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
# SPDX-License-Identifier: LGPL-3.0-or-later
#
# Standalone Meta Quest 3S ADB provisioning script for QuestNav 2027-1.0.0-beta
# and QuestNavKeepAwake. Runs strictly out-of-process from a pit laptop or
# Orange Pi 5 Pro over USB-C ADB; never linked into YAECE's Java artifact.
#
# What this script handles:
#   1. QuestNav 2027-1.0.0-beta old-APK uninstall requirement:
#      Removes any existing gg.QuestNav.QuestNav installation before installing
#      the 2027-1.0.0-beta APK so Android does not fail with signature or
#      downgrade/beta mismatch errors (INSTALL_FAILED_UPDATE_INCOMPATIBLE).
#   2. ADB Wi-Fi disable to block Meta Horizon OS OTA updates:
#      Runs `adb shell svc wifi disable` so the headset cannot silently pull
#      Meta OS updates over Wi-Fi that break QuestNav or reset power settings.
#      Robot traffic uses wired USB-C Ethernet to the robot radio/SystemCore.
#   3. QuestNavKeepAwake setup:
#      Installs com.questnav.keepawake (when --keepawake-apk is provided),
#      grants android.permission.WRITE_SECURE_SETTINGS, applies stay-awake
#      settings, and launches com.questnav.keepawake/.MainActivity so the
#      headset stays awake and tracking inside a dark robot enclosure.

set -eu

QUESTNAV_PKG="gg.QuestNav.QuestNav"
KEEPAWAKE_PKG="com.questnav.keepawake"
KEEPAWAKE_ACTIVITY="com.questnav.keepawake/.MainActivity"
QUESTNAV_VERSION_NOTE="2027-1.0.0-beta"

DRY_RUN=0
SKIP_WIFI_DISABLE=0
SERIAL=""
QUESTNAV_APK=""
KEEPAWAKE_APK=""

usage() {
  cat <<'EOF'
Usage: quest3s_keepawake_setup.sh [OPTIONS]

Provisions a Meta Quest 3S headset over ADB for QuestNav 2027-1.0.0-beta and
QuestNavKeepAwake.

Options:
  --serial <id>            Target a specific ADB device serial (`adb devices`).
  --questnav-apk <path>    Path to QuestNav 2027-1.0.0-beta APK to install
                           after uninstalling any prior gg.QuestNav.QuestNav.
  --keepawake-apk <path>   Path to QuestNavKeepAwake APK to install.
  --skip-wifi-disable      Do not run `adb shell svc wifi disable`.
  --dry-run                Print every ADB command without executing it.
  -h, --help               Show this help text and exit.

Examples:
  sh tools/coprocessor_napa_opi5/quest3s_keepawake_setup.sh --dry-run
  sh tools/coprocessor_napa_opi5/quest3s_keepawake_setup.sh \
      --questnav-apk ./QuestNav-2027-1.0.0-beta.apk \
      --keepawake-apk ./QuestNavKeepAwake.apk
EOF
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    --serial)
      [ "$#" -ge 2 ] || { echo "Error: --serial requires a value." >&2; exit 2; }
      SERIAL="$2"
      shift 2
      ;;
    --questnav-apk)
      [ "$#" -ge 2 ] || { echo "Error: --questnav-apk requires a path." >&2; exit 2; }
      QUESTNAV_APK="$2"
      shift 2
      ;;
    --keepawake-apk)
      [ "$#" -ge 2 ] || { echo "Error: --keepawake-apk requires a path." >&2; exit 2; }
      KEEPAWAKE_APK="$2"
      shift 2
      ;;
    --skip-wifi-disable)
      SKIP_WIFI_DISABLE=1
      shift
      ;;
    --dry-run)
      DRY_RUN=1
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Error: Unknown argument: $1" >&2
      usage >&2
      exit 2
      ;;
  esac
done

run_adb() {
  if [ "$DRY_RUN" -eq 1 ]; then
    if [ -n "$SERIAL" ]; then
      printf '[dry-run] adb -s %s' "$SERIAL"
    else
      printf '[dry-run] adb'
    fi
    for arg in "$@"; do
      printf ' %s' "$arg"
    done
    printf '\n'
    return 0
  fi

  if [ -n "$SERIAL" ]; then
    adb -s "$SERIAL" "$@"
  else
    adb "$@"
  fi
}

run_adb_best_effort() {
  if [ "$DRY_RUN" -eq 1 ]; then
    run_adb "$@"
    return 0
  fi
  if ! run_adb "$@"; then
    echo "  (ignored non-zero exit; package may not be installed yet)"
  fi
}

if [ "$DRY_RUN" -eq 0 ]; then
  if ! command -v adb >/dev/null 2>&1; then
    echo "Error: adb not found in PATH. Install Android platform-tools first." >&2
    exit 1
  fi
  if [ -n "$QUESTNAV_APK" ] && [ ! -f "$QUESTNAV_APK" ]; then
    echo "Error: QuestNav APK not found: $QUESTNAV_APK" >&2
    exit 1
  fi
  if [ -n "$KEEPAWAKE_APK" ] && [ ! -f "$KEEPAWAKE_APK" ]; then
    echo "Error: QuestNavKeepAwake APK not found: $KEEPAWAKE_APK" >&2
    exit 1
  fi
fi

echo "==> Step 1: Verify ADB connection to Meta Quest 3S"
run_adb devices
if [ "$DRY_RUN" -eq 0 ]; then
  run_adb get-state >/dev/null
fi

echo "==> Step 2: Enforce QuestNav ${QUESTNAV_VERSION_NOTE} clean old-APK uninstall"
# QuestNav 2027-1.0.0-beta requires removing any older QuestNav APK first to
# avoid Android signature mismatch or upgrade failure.
run_adb_best_effort uninstall "$QUESTNAV_PKG"
if [ -n "$QUESTNAV_APK" ]; then
  echo "==> Installing QuestNav ${QUESTNAV_VERSION_NOTE} APK: $QUESTNAV_APK"
  run_adb install "$QUESTNAV_APK"
else
  echo "  Note: --questnav-apk not supplied; install QuestNav ${QUESTNAV_VERSION_NOTE} APK after uninstall."
fi

echo "==> Step 3: Disable Quest 3S Wi-Fi to block silent Meta Horizon OS OTA updates"
if [ "$SKIP_WIFI_DISABLE" -eq 1 ]; then
  echo "  Skipping Wi-Fi disable (--skip-wifi-disable specified)."
else
  # Keeping Wi-Fi off blocks unscheduled Meta OS OTA updates at competitions.
  # Connect Quest 3S to SystemCore/robot switch via USB-C to Ethernet instead.
  run_adb shell svc wifi disable
fi

echo "==> Step 4: Configure and launch QuestNavKeepAwake (${KEEPAWAKE_PKG})"
if [ -n "$KEEPAWAKE_APK" ]; then
  run_adb_best_effort uninstall "$KEEPAWAKE_PKG"
  run_adb install "$KEEPAWAKE_APK"
fi

# Grant WRITE_SECURE_SETTINGS so QuestNavKeepAwake can override sleep timeouts
# and emit prox_close keep-awake intents while mounted in a robot enclosure.
run_adb shell pm grant "$KEEPAWAKE_PKG" android.permission.WRITE_SECURE_SETTINGS
run_adb shell settings put global stay_on_while_plugged_in 7
run_adb shell am start -n "$KEEPAWAKE_ACTIVITY"

echo "==> Done."
echo "Check it: Confirm Wi-Fi is OFF in Quest 3S quick settings, QuestNavKeepAwake"
echo "is running, and QuestNav ${QUESTNAV_VERSION_NOTE} streams poses over wired USB-C Ethernet."
