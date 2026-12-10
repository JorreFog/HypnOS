#!/bin/sh
# Host test of the bring-up kit's bottom-screen script (bottom.sh) on recorded adb output (fixtures/bottom-*, answered
# by fake-adb.sh): a device where everything is in place passes every item; one with the launcher on the wrong
# partition, permissions denied, gestures off, the lists refused, crashes and safe mode fails each of those items with
# the launcher's own words; CRLF from adb's pty is read as LF; no device is exit 2; the report has what an issue needs.
#   sh tools/gaming-lineage/bringup/tests/test-bottom.sh
set -u
here=$(cd "$(dirname "$0")" && pwd)
kit=$here/../bottom.sh
out=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-bringup-test.XXXXXX")
trap 'rm -rf "$out"' EXIT
run=0 failed=0
check() {   # check CONDITION-STATUS what
	run=$((run + 1))
	if [ "$1" -ne 0 ]; then failed=$((failed + 1)); echo "FAIL $2"; fi
}
has() { grep -q -- "$2" "$1"; echo $?; }
line() { grep -E -q -- "^$2 +$3( |$)" "$1"; echo $?; }   # a result line: STATUS item

kit_on() {   # kit_on FIXTURE NAME: stdout to $out/NAME.out, report $out/NAME.txt, status $out/NAME.st
	FAKE_ADB_DIR=$here/fixtures/$1 FAKE_ADB_LOG=$out/$2.unanswered ADB=$here/fake-adb.sh \
		sh "$kit" -o "$out/$2.txt" > "$out/$2.out" 2>&1
	echo $? > "$out/$2.st"
}

# ---- a device with everything in place
kit_on bottom-good good
check "$(test "$(cat "$out/good.st")" = 0; echo $?)" "good: exit 0 (got $(cat "$out/good.st"))"
for item in installed privileged privileged-flag persistent REAL_GET_TASKS START_TASKS_FROM_RECENTS REORDER_TASKS REMOVE_TASKS \
		READ_FRAME_BUFFER START_ACTIVITIES_FROM_BACKGROUND SYSTEM_ALERT_WINDOW INTERNAL_SYSTEM_WINDOW MONITOR_INPUT \
		MANAGE_ACTIVITY_TASKS QUERY_ALL_PACKAGES process secondary-home bottom-screen bottom-log gestures gesture-windows \
		task-listener recent-tasks apps hidden-calls safe-mode crashes; do
	check "$(line "$out/good.out" PASS "$item")" "good: $item passes"
done
check "$(has "$out/good.out" ' 0 warnings, 0 failed')" "good: no warning, no failure"
check "$(has "$out/good.out" 'PASS  process                      pid 1234$')" "good: the pid read through adb's CRLF as 1234"
check "$(test ! -s "$out/good.unanswered"; echo $?)" "good: every adb command the kit runs has a recorded answer ($(cat "$out/good.unanswered" 2>/dev/null | tr '\n' ';'))"
check "$(has "$out/good.txt" '^device:      odin2thor / AYN Thor$')" "good: the report names the device"
check "$(has "$out/good.txt" '^build:       hypnos/lineage_hypnos_thor/odin2thor:16/')" "good: the report has the build (CRLF dropped)"
check "$(has "$out/good.txt" '^hypnos:      thor lite, LineageOS 24.0-')" "good: the report has the HypnOS product, edition and LineageOS version"
check "$(has "$out/good.txt" '^result:      27 passed, 0 warnings, 0 failed$')" "good: the report's result line"
check "$(has "$out/good.txt" 'android.permission.REAL_GET_TASKS: granted=true')" "good: the report lists the permissions"

# ---- a device where it went wrong
kit_on bottom-bad bad
check "$(test "$(cat "$out/bad.st")" = 1; echo $?)" "bad: exit 1 (got $(cat "$out/bad.st"))"
check "$(line "$out/bad.out" FAIL privileged)" "bad: an APK on /system_ext/app fails 'privileged'"
check "$(line "$out/bad.out" FAIL privileged-flag)" "bad: no PRIVILEGED flag fails"
for p in REAL_GET_TASKS START_TASKS_FROM_RECENTS START_ACTIVITIES_FROM_BACKGROUND SYSTEM_ALERT_WINDOW; do
	check "$(line "$out/bad.out" FAIL "$p")" "bad: $p denied fails"
done
check "$(line "$out/bad.out" PASS REMOVE_TASKS)" "bad: a granted one still passes"
check "$(has "$out/bad.out" 'FAIL  REAL_GET_TASKS               denied: the Running tab says')" "bad: a denied permission says what it breaks"
check "$(line "$out/bad.out" FAIL secondary-home)" "bad: SECONDARY_HOME resolving to FallbackHome fails"
check "$(has "$out/bad.out" 'com.android.settings/.FallbackHome')" "bad: and says what it resolves to"
check "$(line "$out/bad.out" FAIL bottom-screen)" "bad: no BottomActivity on display 1 fails"
check "$(has "$out/bad.out" 'FAIL  gestures                     window gestures off: no SYSTEM_ALERT_WINDOW')" "bad: gestures off fails with the launcher's reason"
check "$(line "$out/bad.out" FAIL gesture-windows)" "bad: no strip windows fails"
check "$(line "$out/bad.out" WARN task-listener)" "bad: no task listener warns (it polls)"
check "$(line "$out/bad.out" FAIL recent-tasks)" "bad: the recent tasks refused fails"
check "$(line "$out/bad.out" FAIL apps)" "bad: the apps not listed fails"
check "$(line "$out/bad.out" WARN hidden-calls)" "bad: a hidden call missing warns (its fallback)"
check "$(line "$out/bad.out" FAIL safe-mode)" "bad: safe mode fails"
check "$(has "$out/bad.out" 'FAIL  crashes                      1 in logcat -b crash, 1 reported by the launcher')" "bad: the crashes counted from both"
check "$(has "$out/bad.txt" '^---- files/last-crash.txt$')" "bad: the report has the last crash's file"
check "$(has "$out/bad.txt" 'hypnos-crash( 2201): CRASH in thread "hypnos-apps"')" "bad: the report has the crash report's lines"
check "$(has "$out/bad.txt" 'FATAL EXCEPTION: hypnos-apps')" "bad: the report has logcat -b crash"
check "$(test ! -s "$out/bad.unanswered"; echo $?)" "bad: every adb command answered"

# ---- no device: exit 2 and a word on what to do, no report
mkdir -p "$out/none"
FAKE_ADB_DIR=$out/none ADB=$here/fake-adb.sh sh "$kit" -o "$out/none.txt" > "$out/none.out" 2>&1
st=$?
check "$(test "$st" = 2; echo $?)" "no device: exit 2 (got $st)"
check "$(has "$out/none.out" 'no device over adb')" "no device: says so"
check "$(test ! -e "$out/none.txt"; echo $?)" "no device: no report written"
# ---- bad options
sh "$kit" -x > /dev/null 2>&1; st=$?
check "$(test "$st" = 2; echo $?)" "an unknown option: exit 2 (got $st)"

echo "bring-up bottom.sh: $run checks, $failed failed"
[ "$failed" -eq 0 ]
