#!/bin/sh
# HypnOS bring-up kit, the bottom screen (docs/gaming-lineage/launcher.md, "Fail soft and the platform's rules"): checks over adb that the launcher's bottom
# screen, its switcher and its window gestures are in place on a device, prints PASS / WARN / FAIL per item, and
# writes one file to paste into an issue. adb only, POSIX sh; nothing is changed on the device.
#
#   tools/gaming-lineage/bringup/bottom.sh [-s SERIAL] [-o REPORT]
#     -s SERIAL   the device (else adb's only one, or $ANDROID_SERIAL)
#     -o REPORT   the report's file (default ./hypnos-bringup-bottom.txt)
#   ADB=...       the adb to run (default: adb on the PATH; the host test passes a recorded one)
#
# Exit status: 0 every item passed (warnings allowed), 1 at least one failed, 2 no device or bad options.
set -u
ADB=${ADB:-adb}
PKG=org.hypnos.launcher
report=./hypnos-bringup-bottom.txt
serial=
while [ $# -gt 0 ]; do
	case "$1" in
		-s) [ $# -ge 2 ] || { echo "bottom.sh: -s needs a serial" >&2; exit 2; }; serial=$2; shift 2 ;;
		-o) [ $# -ge 2 ] || { echo "bottom.sh: -o needs a file" >&2; exit 2; }; report=$2; shift 2 ;;
		-h|--help) sed -n '2,13p' "$0"; exit 0 ;;
		*) echo "bottom.sh: unknown option $1" >&2; exit 2 ;;
	esac
done

work=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-bringup.XXXXXX") || exit 2
trap 'rm -rf "$work"' EXIT
trap 'exit 130' INT TERM

adb() { if [ -n "$serial" ]; then "$ADB" -s "$serial" "$@"; else "$ADB" "$@"; fi; }
# a command's output into a file of the work folder (its name: what it is), carriage returns dropped
grab() { name=$1; shift; adb "$@" 2>&1 | tr -d '\r' > "$work/$name"; }

passes=0 warns=0 fails=0
: > "$work/results"
result() {   # result PASS|WARN|FAIL item detail
	printf '%-4s  %-28s %s\n' "$1" "$2" "$3" | tee -a "$work/results"
	case $1 in PASS) passes=$((passes + 1)) ;; WARN) warns=$((warns + 1)) ;; *) fails=$((fails + 1)) ;; esac
}

state=$(adb get-state 2>/dev/null | tr -d '\r')
if [ "$state" != device ]; then
	echo "bottom.sh: no device over adb (state: ${state:-none}); plug the Thor in with USB debugging on" >&2
	exit 2
fi

grab props shell getprop
grab path shell pm path "$PKG"
grab package shell dumpsys package "$PKG"
grab pid shell pidof "$PKG"
grab home2 shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.SECONDARY_HOME
grab displays shell dumpsys display
grab activities shell dumpsys activity activities
grab windows shell dumpsys window windows
grab log logcat -d -v brief -s hypnos:V hypnos-crash:V HypnosGestures:V HypnosSwitcher:V HypnosTaskWatch:V HypnosApps:V HypnosMoves:V HypnosAutoLaunch:V HypnosFirstRun:V AndroidRuntime:E
grab crash logcat -d -b crash -v brief
# the launcher's last crash report (Safe: files/last-crash.txt); readable with adb root (userdebug), else nothing
grab lastcrash shell cat /data/user/0/$PKG/files/last-crash.txt
grep -q '^CRASH in thread' "$work/lastcrash" || : > "$work/lastcrash"

prop() { sed -n "s/^\[$1\]: \[\(.*\)\]$/\1/p" "$work/props" | head -n 1; }

# ---- installed, where and how
p=$(sed -n 's/^package://p' "$work/path" | head -n 1)
if [ -z "$p" ]; then
	result FAIL installed "$PKG is not installed (pm path is empty): HYPNOS_LAUNCHER=hypnos in the product?"
else
	result PASS installed "$p"
	case $p in
		*/system_ext/priv-app/*) result PASS privileged "on /system_ext/priv-app" ;;
		*/priv-app/*) result WARN privileged "on a priv-app folder, but not system_ext's: $p" ;;
		/data/*) result FAIL privileged "an update on /data replaces the system copy: its privileges and the platform key's may be lost ($p)" ;;
		*) result FAIL privileged "not on a priv-app folder: privileged permissions are never granted ($p)" ;;
	esac
fi
if grep -q 'privateFlags=\[.*PRIVILEGED' "$work/package"; then result PASS privileged-flag "PRIVILEGED in its flags"
elif [ -n "$p" ]; then result FAIL privileged-flag "the package manager doesn't count it privileged"; fi
if grep -q 'pkgFlags=\[.*PERSISTENT' "$work/package"; then result PASS persistent "PERSISTENT: the process is kept"
elif [ -n "$p" ]; then result WARN persistent "not persistent: the bottom screen may start slowly after a kill"; fi

# ---- permissions (each: what fails without it)
perm() {   # perm NAME what-breaks
	line=$(grep -m 1 "android.permission.$1: granted=" "$work/package")
	case $line in
		*granted=true*) result PASS "$1" granted ;;
		*granted=false*) result FAIL "$1" "denied: $2" ;;
		*) result FAIL "$1" "not requested or not listed: $2" ;;
	esac
}
perm REAL_GET_TASKS "the Running tab says it can't see open apps"
perm START_TASKS_FROM_RECENTS "a card resumes by moveTaskToFront or a relaunch instead"
perm REORDER_TASKS "a card's moveTaskToFront fallback fails"
perm REMOVE_TASKS "Close and Close all do nothing"
perm READ_FRAME_BUFFER "the cards have no pictures (plates instead)"
perm START_ACTIVITIES_FROM_BACKGROUND "the Home button may not bring the launcher over a game"
perm SYSTEM_ALERT_WINDOW "no window gestures at all (the notice says so)"
perm INTERNAL_SYSTEM_WINDOW "gesture strips take 20dp from the game; moves to the other screen fall back"
perm MONITOR_INPUT "gesture strips take 20dp from the game"
perm MANAGE_ACTIVITY_TASKS "the Running tab polls; pad chords act on the top screen only"
perm QUERY_ALL_PACKAGES "the drawer misses apps"

# ---- running, and where
pid=$(tr -cd '0-9 ' < "$work/pid")
if [ -n "${pid# }" ]; then result PASS process "pid $pid"; else result FAIL process "no $PKG process"; fi
if grep -q "$PKG/.BottomActivity" "$work/home2"; then result PASS secondary-home "SECONDARY_HOME resolves to BottomActivity"
else result FAIL secondary-home "SECONDARY_HOME resolves to: $(tail -n 1 "$work/home2") (config_secondaryHomePackage, HypnosLauncherFrameworksOverlay)"; fi
# the bottom panel: a display other than 0 that is built in (a TV is external)
ndisp=$(grep -c '^  mDisplayId=' "$work/displays")
bottom_on=$(awk '/^Display #/ { d = $2 } /BottomActivity/ && d != "#0" && d != "" { print d; exit }' "$work/activities")
if [ -n "$bottom_on" ]; then result PASS bottom-screen "BottomActivity on display $bottom_on"
else result FAIL bottom-screen "no BottomActivity on a second display ($ndisp displays known)"; fi

# ---- the log's lines (the launcher's own words for what it could and couldn't do)
logline() { grep -m 1 -- "$1" "$work/log"; }
if l=$(logline 'bottom screen on display'); then result PASS bottom-log "${l#*: }"; else result WARN bottom-log "no 'bottom screen on display' line (the log rotated, or it never started)"; fi
if l=$(logline 'window gestures off:'); then result FAIL gestures "${l#*: }"
elif l=$(logline 'window gestures on:'); then
	case $l in *"spy strips true"*) result PASS gestures "${l#*: }" ;; *) result WARN gestures "${l#*: } (ordinary strips: 20dp taken from the game)" ;; esac
elif grep -q 'hypnos-crash.*safe mode:' "$work/log"; then result WARN gestures "off: the launcher is in safe mode (below)"
else result WARN gestures "no window gestures line in the log"; fi
if grep -q 'hypnos-gesture-hinge' "$work/windows"; then result PASS gesture-windows "$(grep -c 'hypnos-gesture-' "$work/windows") strip windows"
else result FAIL gesture-windows "no hypnos-gesture-* windows in dumpsys window"; fi
if l=$(logline 'task stack listener on'); then result PASS task-listener "told of task changes"
elif l=$(logline 'no task stack listener'); then result WARN task-listener "${l#*: } (it polls instead)"
else result WARN task-listener "no listener line (the Running tab was never opened?)"; fi
if l=$(logline "the recent tasks can't be listed"); then result FAIL recent-tasks "${l#*: }"; else result PASS recent-tasks "no refusal logged"; fi
if l=$(logline 'the apps could not be listed'); then result FAIL apps "${l#*: }"; else result PASS apps "no refusal logged"; fi
if l=$(grep -m 1 'no startActivityFromRecents\|no removeTask\|no task snapshots\|no moveRootTaskToDisplay\|no getFocusedRootTaskInfo' "$work/log"); then
	result WARN hidden-calls "${l#*: } (its fallback is used)"
else result PASS hidden-calls "none missing"; fi
# safe mode: the launcher started again after crashing twice within a minute (Safe; the tag hypnos-crash)
if l=$(grep -m 1 'hypnos-crash.*safe mode:' "$work/log"); then result FAIL safe-mode "${l#*: } (the crash reports are in the report)"
else result PASS safe-mode "a normal start"; fi
# crashes: the crash buffer's FATAL EXCEPTION blocks naming the launcher, and the launcher's own reports
n=$(grep -c "Process: $PKG" "$work/crash")
k=$(grep -c 'hypnos-crash.*CRASH in thread' "$work/log")
if [ "$n" -gt 0 ] || [ "$k" -gt 0 ]; then result FAIL crashes "$n in logcat -b crash, $k reported by the launcher: see the report"
else result PASS crashes "none in logcat -b crash"; fi

# ---- the report
{
	echo "HypnOS bring-up: bottom screen"
	echo "device:      $(prop ro.product.device) / $(prop ro.product.model)"
	echo "build:       $(prop ro.build.fingerprint)"
	echo "hypnos:      $(prop ro.hypnos.product) $(prop ro.hypnos.edition), LineageOS $(prop ro.lineage.version)"
	echo "date:        $(date -u '+%Y-%m-%d %H:%M UTC')"
	echo "result:      $passes passed, $warns warnings, $fails failed"
	echo
	cat "$work/results"
	echo
	echo "---- package ($PKG): path, flags, permissions"
	cat "$work/path"
	grep -E 'codePath=|versionName=|pkgFlags=|privateFlags=|android.permission.[A-Z_]+: granted=' "$work/package"
	echo
	echo "---- SECONDARY_HOME"
	cat "$work/home2"
	echo
	echo "---- the launcher's log lines (last 60, crash reports apart)"
	grep -v 'hypnos-crash' "$work/log" | tail -n 60
	echo
	echo "---- the launcher's crash reports (hypnos-crash, last 120 lines)"
	grep 'hypnos-crash' "$work/log" | tail -n 120
	if [ -s "$work/lastcrash" ]; then
		echo
		echo "---- files/last-crash.txt"
		head -c 24576 "$work/lastcrash"
	fi
	echo
	echo "---- crashes of $PKG (logcat -b crash, last 80 lines)"
	grep -B 1 -A 30 "Process: $PKG" "$work/crash" | tail -n 80
} > "$report"
echo
echo "$passes passed, $warns warnings, $fails failed. The report: $report (paste it into an issue)"
[ "$fails" -eq 0 ]
