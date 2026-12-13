#!/usr/bin/env bash

#
# Kiwix Android
# Copyright (c) 2026 Kiwix <android.kiwix.org>
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program. If not, see <http://www.gnu.org/licenses/>.
#
#

# Enable Wi-Fi on the emulator
adb shell svc wifi enable
# Stop a crashing process from putting up a dialog that holds window focus, which fails
# every Espresso interaction with RootViewWithoutFocusException. Only takes effect on API
# 30+ (ActivityTaskManagerService applies it immediately; older releases ignore it).
# `|| true` so this cannot itself become a new source of failures.
adb shell settings put global hide_error_dialogs 1 || true
adb logcat -c
# Check if the stylus_handwriting_enabled setting exists before disabling
if adb shell settings list secure | grep -q "stylus_handwriting_enabled"; then
  adb shell settings put secure stylus_handwriting_enabled 0
fi
# shellcheck disable=SC2035
adb logcat TestRunner:I AndroidRuntime:E ActivityManager:W *:E -v color &

PACKAGE_NAME="org.kiwix.kiwixmobile"
TEST_PACKAGE_NAME="${PACKAGE_NAME}.test"
TEST_SERVICES_PACKAGE="androidx.test.services"
TEST_ORCHESTRATOR_PACKAGE="androidx.test.orchestrator"
# Function to check if the application is installed
is_app_installed() {
  adb shell pm list packages | grep -q "$1"
}

adb shell rm -f "/data/data/${PACKAGE_NAME}/files/fail_fast_marker" 2>/dev/null || true

if is_app_installed "$PACKAGE_NAME"; then
  # Delete the application to properly run the test cases.
  adb uninstall "${PACKAGE_NAME}"
fi

if is_app_installed "$TEST_PACKAGE_NAME"; then
  # Delete the test application to properly run the test cases.
  adb uninstall "${TEST_PACKAGE_NAME}"
fi

if is_app_installed "$TEST_SERVICES_PACKAGE"; then
  adb uninstall "${TEST_SERVICES_PACKAGE}"
fi

if is_app_installed "$TEST_ORCHESTRATOR_PACKAGE"; then
  adb uninstall "${TEST_ORCHESTRATOR_PACKAGE}"
fi

# NUM_SHARDS/SHARD_INDEX split the suite via AndroidJUnitRunner's built-in sharding.
shard_args=()
if [ "${NUM_SHARDS:-1}" -gt 1 ]; then
  shard_args=(
    "-Pandroid.testInstrumentationRunnerArguments.numShards=${NUM_SHARDS}"
    "-Pandroid.testInstrumentationRunnerArguments.shardIndex=${SHARD_INDEX:-0}"
  )
fi

# A hung emulator (seen on API 25) never starts the tests after Gradle dispatches them. Kill Gradle
# if no test run starts within 50 seconds of dispatch, so the action retries on a fresh emulator.
stall_watchdog() {
  local gradle_pid="$1" log="$2"
  until grep -q "Running tests on devices" "$log"; do
    kill -0 "$gradle_pid" 2>/dev/null || return 0
    sleep 5
  done
  for _ in $(seq 10); do
    adb logcat -d -s TestRunner:I | grep -q "run started" && return 0
    kill -0 "$gradle_pid" 2>/dev/null || return 0
    sleep 5
  done
  echo "No test run started within 50 seconds of dispatch; killing Gradle so the step retries" >&2
  kill "$gradle_pid"
}

gradle_log="$(mktemp)"
./gradlew jacocoInstrumentationTestReport "${shard_args[@]}" > >(tee "$gradle_log") 2>&1 &
gradle_pid=$!
stall_watchdog "$gradle_pid" "$gradle_log" &
watchdog_pid=$!
if wait "$gradle_pid"; then
  kill "$watchdog_pid" 2>/dev/null || true
  echo "jacocoInstrumentationTestReport succeeded" >&2
else
  kill "$watchdog_pid" 2>/dev/null || true
  adb exec-out screencap -p >screencap.png
  exit 1
fi
