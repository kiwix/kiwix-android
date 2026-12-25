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

# Source this file. Call `restart_adb_server` before the first adb command, and
# `run_gradle_with_stall_watchdog <gradle args>` instead of `./gradlew`.

# The emulator starts before any adb server exists, so the first adb call at boot fails with
# "device offline". Start from a fresh server and wait until the emulator is connected.
restart_adb_server() {
  adb kill-server || true
  adb start-server || true
  timeout 60 adb wait-for-device || true
}

# Printed when a stall is detected, to show whether the host or the device is stuck.
# Every command is bounded so the diagnostics cannot hang themselves.
dump_stall_diagnostics() {
  echo "::group::Stall diagnostics" >&2
  echo "--- host adb and java processes" >&2
  ps -eo pid,etime,args | grep -E '[a]db|[j]ava' | cut -c1-220 >&2 || true
  echo "--- adb devices" >&2
  timeout 10 adb devices -l >&2 || true
  local pid
  for pid in $(jcmd -l 2>/dev/null | grep -v JCmd | awk '{print $1}'); do
    echo "--- thread dump of java process $pid" >&2
    timeout 15 jcmd "$pid" Thread.print 2>&1 | head -150 >&2 || true
  done
  echo "--- device processes" >&2
  timeout 15 adb shell ps >&2 || true
  echo "--- device package manager and installd log" >&2
  timeout 15 adb logcat -d -v time PackageManager:V installd:V '*:W' | tail -150 >&2 || true
  echo "::endgroup::" >&2
}

# A hung emulator (seen on API 25) never starts the tests after Gradle dispatches them. Kill Gradle
# if no test run starts within 50 seconds of dispatch, so the action retries on a fresh emulator.
stall_watchdog() {
  local gradle_pid="$1" log="$2"
  until grep -q "Running tests on devices" "$log"; do
    kill -0 "$gradle_pid" 2>/dev/null || return 0
    sleep 5
  done
  for _ in $(seq 10); do
    timeout 10 adb logcat -d -s TestRunner:I | grep -q "run started" && return 0
    kill -0 "$gradle_pid" 2>/dev/null || return 0
    sleep 5
  done
  echo "No test run started within 50 seconds of dispatch; collecting diagnostics, then killing Gradle so the step retries" >&2
  dump_stall_diagnostics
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
