#!/bin/sh
# tools/gaming-lineage/bringup/thormenu.sh against recorded adb output (tests/thormenu: a Thor where ThorMenu is
# right, one where much is wrong, no device at all), through tests/fake-adb: each item's PASS or FAIL, the exit
# status, the report's file, and that nothing on the device is pressed unless --press is given.
#   sh tools/gaming-lineage/bringup/tests/thormenu-test.sh
set -u
here=$(cd "$(dirname "$0")" && pwd)
script=$here/../thormenu.sh
tmp=$(mktemp -d "${TMPDIR:-/tmp}/thormenu-bringup-test.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
n=0
bad=0
check() { # check "what" command...
	n=$((n + 1))
	what=$1
	shift
	if "$@"; then :; else bad=$((bad + 1)); echo "FAIL: $what"; fi
}
has() { grep -q -- "$2" "$1"; }
run() { # run FIXTURE OUT [args...]: the script's output in $tmp/OUT, its status in $tmp/OUT.rc
	fx=$1 o=$2
	shift 2
	FAKE_ADB_DIR=$here/thormenu/$fx FAKE_ADB_LOG=$tmp/$o.calls ADB=$here/thormenu/fake-adb \
		sh "$script" -o "$tmp/$o.report" "$@" > "$tmp/$o" 2>&1
	echo $? > "$tmp/$o.rc"
}
rc() { [ "$(cat "$tmp/$1.rc")" = "$2" ]; }

# a Thor where everything is right
run good good
check "good: exit 0" rc good 0
check "good: no FAIL" sh -c "! grep -q '^FAIL' '$tmp/good'"
check "good: 17 items passed" has "$tmp/good" "== 17 passed, 0 failed, 0 warnings"
for item in installed privileged persistent permissions running selinux "overlay lineage" "overlay framework" \
	"key handler config" "key handler " "hwd " "hwd socket" crashes "safe mode" "start-up parts" selinux-denials; do
	check "good: $item passes" grep -q "^PASS  $item" "$tmp/good"
done
check "good: every permission of the manifest is checked" has "$tmp/good" "all 31 granted"
check "good: nothing pressed without --press" sh -c "! grep -q 'input' '$tmp/good.calls'"
check "good: the report is written" test -s "$tmp/good.report"
check "good: the report has the build" has "$tmp/good.report" "build:       AYN/lineage_odin2thor"
check "good: the report has the results" has "$tmp/good.report" "PASS  key handler"
check "good: the report has the package's flags" has "$tmp/good.report" "privateFlags=\[ .*PRIVILEGED"
check "good: the report has the log's excerpt" has "$tmp/good.report" "ThorMenu: hwd: subscribed"
run good press --press
check "press: the key opens the menu" grep -q "^PASS  key opens menu" "$tmp/press"
check "press: pressed twice (opened, closed)" test "$(grep -c 'input keyevent KEYCODE_F24' "$tmp/press.calls")" = 2

# a Thor where much is wrong
run bad bad --press
check "bad: exit 1" rc bad 1
check "bad: the wrong path" grep -q "^FAIL  installed .*at /system/priv-app/ThorMenu" "$tmp/bad"
check "bad: the permissions not granted, by name" grep -q "^FAIL  permissions .*CONTROL_DEVICE_STATE INJECT_EVENTS POST_NOTIFICATIONS" "$tmp/bad"
check "bad: no process" grep -q "^FAIL  running" "$tmp/bad"
check "bad: an overlay off" grep -q "^FAIL  overlay lineage .*not enabled" "$tmp/bad"
check "bad: the overlay's array without ThorMenu" grep -q "^FAIL  key handler config" "$tmp/bad"
check "bad: the key handler not loaded" grep -q "^FAIL  key handler  .*couldn't load it" "$tmp/bad"
check "bad: hwd refused" grep -q "^FAIL  hwd  .*Permission denied" "$tmp/bad"
check "bad: no hwd socket" grep -q "^FAIL  hwd socket" "$tmp/bad"
check "bad: the crashes counted" grep -q "^FAIL  crashes .*2 crash(es) under ThorMenuCrash, 2 FATAL" "$tmp/bad"
check "bad: safe mode" grep -q "^FAIL  safe mode" "$tmp/bad"
check "bad: the part that didn't start, named" grep -q "^FAIL  start-up parts .*extra-dim" "$tmp/bad"
check "bad: the SELinux denial" grep -q "^FAIL  selinux-denials .*connectto" "$tmp/bad"
check "bad: the key opens nothing" grep -q "^FAIL  key opens menu" "$tmp/bad"
check "bad: the report says how many failed" has "$tmp/bad.report" "result:      4 passed, 13 failed"
check "bad: the report lists each permission" has "$tmp/bad.report" "android.permission.INJECT_EVENTS: NOT granted"

# no device
mkdir -p "$tmp/nodev"
FAKE_ADB_DIR=$tmp/nodev ADB=$here/thormenu/fake-adb sh "$script" -o "$tmp/none.report" > "$tmp/none" 2>&1
echo $? > "$tmp/none.rc"
check "no device: exit 2" rc none 2
check "no device: said" grep -q "^FAIL  device .*no device" "$tmp/none"
check "no device: a report anyway" has "$tmp/none.report" "no device"
check "bad options: exit 2" sh -c "ADB=$here/thormenu/fake-adb sh '$script' --nope > /dev/null 2>&1; [ \$? = 2 ]"
check "--help prints the usage" sh -c "sh '$script' --help | grep -q -- '--press'"
# POSIX: the script parses in dash and in bash's POSIX mode where they're installed
for shell in dash posh; do
	command -v $shell > /dev/null 2>&1 && check "parses in $shell" $shell -n "$script"
done
check "parses in bash --posix" bash --posix -n "$script"

echo "bring-up thormenu.sh: $n checks, $bad failed"
[ "$bad" -eq 0 ]
