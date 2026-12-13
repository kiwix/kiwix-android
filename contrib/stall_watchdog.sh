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

# Source this file, then call `run_gradle_with_stall_watchdog <gradle args>` instead of `./gradlew`.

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

# Runs ./gradlew with the given arguments and returns its exit status.
run_gradle_with_stall_watchdog() {
  local gradle_log gradle_pid watchdog_pid status
  gradle_log="$(mktemp)"
  ./gradlew "$@" > >(tee "$gradle_log") 2>&1 &
  gradle_pid=$!
  stall_watchdog "$gradle_pid" "$gradle_log" &
  watchdog_pid=$!
  wait "$gradle_pid"
  status=$?
  kill "$watchdog_pid" 2>/dev/null || true
  return "$status"
}
