#!/bin/sh
# The bring-up kit's parsing on a PC (docs/gaming-lineage/bringup.md): run.sh and each area's script against recorded
# adb output (tests/fixtures/<recording>/, answered by tests/fake-adb), no device. Each recording's items must come out
# PASS, FAIL, WARN or SKIP as listed here; the report must hold the header, every line, the counts and the evidence.
# Also: the scripts are POSIX sh (dash parses and runs them), the top area's permissions are the manifest's.
#   sh tools/gaming-lineage/bringup/tests/test-bringup.sh
here=$(cd "$(dirname "$0")" && pwd)
kit=$(cd "$here/.." && pwd)
repo=$(cd "$kit/../../.." && pwd)
out=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-bringup-test.XXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 130' INT TERM
fails=0
passed=0
check() {	# check OK WHAT
	if [ "$1" = 0 ]; then passed=$((passed + 1)); else fails=$((fails + 1)); echo "FAIL bringup: $2"; fi
}
sh_=sh
command -v dash > /dev/null 2>&1 && sh_=dash

# run RECORDING [ARGS...]: the kit against a recording; its output in $out/<recording>.out, the report .txt, status .rc
run() {
	r=$1
	shift
	ADB="$sh_ $here/fake-adb" FAKE_ADB_DIR=$here/fixtures/$r FAKE_ADB_MISSING=$out/$r.missing \
		$sh_ "$kit/run.sh" -s FAKE123 -o "$out/$r.txt" "$@" > "$out/$r.out" 2>&1
	echo $? > "$out/$r.rc"
}

# expect RECORDING STATUS ITEM...: each item's line in the run's output has that status
expect() {
	r=$1
	st=$2
	shift 2
	for i in "$@"; do
		got=$(awk -v i="$i" '$2 == i { print $1 }' "$out/$r.out" | head -n 1)
		[ "$got" = "$st" ]; check $? "$r: $i is ${got:-missing}, expected $st"
	done
}

# ---- POSIX sh ------------------------------------------------------------------------------------------------------
for f in "$kit"/*.sh "$here/fake-adb" "$here/test-bringup.sh"; do
	$sh_ -n "$f" 2> "$out/syntax"; check $? "$(basename "$f") parses with $sh_: $(cat "$out/syntax")"
	# (bash-only words that dash would take some other way, or not at all; not this file, which names them)
	[ "$f" = "$here/test-bringup.sh" ] && continue
	grep -nE '(^|[^a-z])(local|function|source|declare|typeset)[ ]|\[\[|\$\{[a-zA-Z_]+//|<<<|\$\(<' "$f" | grep -v '^[0-9]*:[[:space:]]*#' > "$out/bashisms"
	[ ! -s "$out/bashisms" ]; check $? "$(basename "$f") uses bash-only syntax: $(head -n 1 "$out/bashisms")"
done

# ---- a good device ---------------------------------------------------------------------------------------------------
run good top
[ "$(cat "$out/good.rc")" = 0 ]; check $? "good: run.sh exits 0 (it said $(cat "$out/good.rc")): $(tail -n 3 "$out/good.out")"
expect good PASS top.installed top.privileged top.persistent top.permissions top.platform-signed top.all-files top.privapp \
	top.home-role top.running top.home-shown top.start top.library top.start-parts top.hwd top.crashes top.selinux \
	top.bootanimation top.boot-completed top.navbar top.firstrun-helper top.overlay.launcher.frameworks \
	top.overlay.homeboot.frameworks top.overlay.homeboot.settingsprovider top.overlay.homeboot.lineagesdk \
	top.overlay.homeboot.lineagesettings top.storage
! grep -qE '^(FAIL|WARN) ' "$out/good.out"; check $? "good: no FAIL or WARN: $(grep -E '^(FAIL|WARN) ' "$out/good.out" | head -n 2)"
grep -q 'all 20 granted' "$out/good.out"; check $? "good: the 20 permissions counted"
grep -q '14 systems, 812 games' "$out/good.out"; check $? "good: the library's size read from the log"
[ ! -s "$out/good.missing" ]; check $? "good: every command the kit runs is in the recording (missing: $(cat "$out/good.missing" 2>/dev/null | tr '\n' ' '))"
for l in 'HypnOS bring-up report' 'device:      AYN AYN Thor (odin2thor)' 'HypnOS:      thor oss' 'SELinux Enforcing' '== top' '== 26 passed, 0 failed, 0 warnings, 0 skipped'; do
	grep -qF "$l" "$out/good.txt"; check $? "good: the report has \"$l\""
done
! grep -q "$(printf '\r')" "$out/good.txt"; check $? "good: no carriage return from the device's line ends in the report"

# ---- a bad device: each fault seen as what it is ---------------------------------------------------------------------
run bad top
[ "$(cat "$out/bad.rc")" = 1 ]; check $? "bad: run.sh exits 1 (it said $(cat "$out/bad.rc"))"
expect bad PASS top.installed top.persistent top.platform-signed top.running top.bootanimation top.boot-completed \
	top.overlay.homeboot.frameworks
expect bad FAIL top.privileged top.permissions top.all-files top.privapp top.home-role top.library top.start-parts \
	top.safe-mode top.overlay.homeboot.lineagesdk
expect bad WARN top.storage top.home-shown top.start top.hwd top.selinux top.navbar top.firstrun-helper top.overlay.launcher.frameworks
grep -q 'not granted: START_ACTIVITIES_FROM_BACKGROUND MONITOR_INPUT=false' "$out/bad.out"; check $? "bad: the permissions not granted named (absent, and granted=false)"
grep -q 'HOME resolves to com.android.settings/.FallbackHome' "$out/bad.out"; check $? "bad: what HOME resolves to instead"
grep -q 'privateFlags: PRIVATE_FLAG_ACTIVITIES_RESIZE_MODE_RESIZEABLE SYSTEM_EXT PARTIALLY_DIRECT_BOOT_AWARE)' "$out/bad.out"; check $? "bad: the flags read without their padding"
grep -q 'Home made in 712 ms' "$out/bad.out"; check $? "bad: the last start's time (after the crashes), not the first's"
for l in '--- privapp allowlist violations' 'MONITOR_INPUT for package org.hypnos.launcher' '--- the crash reports (logcat -s hypnos-crash)' \
	'ClassCastException: java.lang.String cannot be cast to java.util.Set' 'safe mode: 2 crashes within 60 s' '--- files/last-crash.txt' \
	'--- SELinux denials' 'avc:  denied  { connectto }' 'java.lang.SecurityException: Requires MONITOR_INPUT permission' \
	'at org.hypnos.launcher.Library.loadSystems' '== 9 passed, 9 failed, 8 warnings, 0 skipped'; do
	grep -qF -- "$l" "$out/bad.txt"; check $? "bad: the report has \"$l\""
done
# (a logged exception's lines follow it, and nothing of another message: the library's read shows its own stack only)
sed -n '/^--- the library.s read/,/^---/p' "$out/bad.txt" > "$out/libread"
! grep -q 'hypnos-crash' "$out/libread"; check $? "bad: the library's evidence is its own exception, not the lines after it"
grep -q 'Library.loadSystems' "$out/libread"; check $? "bad: the library's evidence has its stack"

# ---- no device, an unknown area, one area ------------------------------------------------------------------------------
run nodevice
[ "$(cat "$out/nodevice.rc")" = 2 ]; check $? "no device: run.sh exits 2 (it said $(cat "$out/nodevice.rc"))"
grep -q 'no device answers adb' "$out/nodevice.out"; check $? "no device: it says so"
run good nosucharea
[ "$(cat "$out/good.rc")" = 2 ] && grep -q 'no area nosucharea' "$out/good.out"; check $? "an unknown area: exit 2, named"
run good top
[ "$(cat "$out/good.rc")" = 0 ] && grep -q '^== top' "$out/good.out"; check $? "one area asked for: run alone"
# an area's script on its own (no run.sh): its lines, its own folder
mkdir -p "$out/alone"
ADB="$sh_ $here/fake-adb" FAKE_ADB_DIR=$here/fixtures/good BRINGUP_DIR=$out/alone $sh_ "$kit/top.sh" > "$out/alone.out" 2>&1 || true
grep -q '^PASS  top.installed' "$out/alone.out"; check $? "top.sh on its own: $(head -n 2 "$out/alone.out")"

# ---- an area of its own (bottom.sh's contract: -s SERIAL -o REPORT, exit 0 / 1 / 2, no lib.sh) ------------------------
# the kit copied with a stand-in area that says what it was given; its lines counted, its report the evidence
mkdir -p "$out/own"
cp "$kit/run.sh" "$kit/lib.sh" "$out/own/"
cat > "$out/own/solo.sh" <<'SOLO'
#!/bin/sh
# a stand-in area of its own: SOLO_RC is its exit status
report=
while [ $# -gt 0 ]; do case $1 in -s) echo "serial $2 state [$("$ADB" get-state)]" > "$(dirname "$0")/solo.args"; shift 2 ;; -o) report=$2; shift 2 ;; *) exit 2 ;; esac; done
[ "${SOLO_RC:-0}" = 2 ] && { echo "solo.sh: no device" >&2; exit 2; }
printf '%-4s  %-28s %s\n' PASS installed "/system_ext/priv-app/X.apk"
printf '%-4s  %-28s %s\n' WARN task-listener "it polls"
[ "${SOLO_RC:-0}" = 1 ] && printf '%-4s  %-28s %s\n' FAIL secondary-home "FallbackHome"
echo "solo evidence line" > "$report"
echo "1 passed. The report: $report"
exit "${SOLO_RC:-0}"
SOLO
for rc in 0 1 2; do
	SOLO_RC=$rc ADB="$sh_ $here/fake-adb" FAKE_ADB_DIR=$here/fixtures/good FAKE_ADB_MISSING=$out/own.missing \
		$sh_ "$out/own/run.sh" -s FAKE123 -o "$out/own-$rc.txt" solo > "$out/own-$rc.out" 2>&1
	echo $? > "$out/own-$rc.rc"
done
grep -q 'serial FAKE123 state \[device\]$' "$out/own/solo.args"; check $? "an area of its own gets -s, and \"$ADB\" (one word) answers as the adb given: $(cat "$out/own/solo.args")"
grep -q '^PASS  solo.installed  *.*priv-app' "$out/own-0.out" && grep -q '^WARN  solo.task-listener' "$out/own-0.out"
check $? "its lines in the kit's layout, named by the area: $(grep solo "$out/own-0.out" | head -n 2)"
[ "$(cat "$out/own-0.rc")" = 0 ] && grep -q '^== 1 passed, 0 failed, 1 warnings' "$out/own-0.txt"; check $? "exit 0: counted with the others ($(tail -n 1 "$out/own-0.out"))"
grep -q '^== evidence: solo' "$out/own-0.txt" && grep -q 'solo evidence line' "$out/own-0.txt"; check $? "its report is the area's evidence"
[ "$(cat "$out/own-1.rc")" = 1 ] && grep -q '^FAIL  solo.secondary-home' "$out/own-1.txt"; check $? "exit 1 with its FAIL line: run.sh exits 1"
[ "$(cat "$out/own-2.rc")" = 1 ] && grep -q '^FAIL  solo.run .*exit 2.*no device' "$out/own-2.txt"; check $? "exit 2 (it stopped): a FAIL saying why, run.sh exits 1"

# ---- the top area's permissions are the manifest's --------------------------------------------------------------------
man=$repo/android/launcher/src/main/AndroidManifest.xml
# (every uses-permission but those capped below the Thor's API level by maxSdkVersion)
want=$(grep '<uses-permission ' "$man" | grep -v 'maxSdkVersion="\(2[0-9]\|3[0-2]\)"' | sed 's/.*android:name="\([^"]*\)".*/\1/' | sort | tr '\n' ' ')
have=$(sed -n '/^PERMS="/,/"$/p' "$kit/top.sh" | tr -d '"' | sed 's/^PERMS=//' | tr ' ' '\n' | grep . | sort | tr '\n' ' ')
[ "$want" = "$have" ]; check $? "top.sh's permissions are the manifest's: manifest [$want] top.sh [$have]"

echo "bringup: $passed checks passed$([ $fails -gt 0 ] && echo ", $fails failed")"
[ $fails = 0 ]
