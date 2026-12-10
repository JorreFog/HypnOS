#!/bin/sh
# ThorMenu on a real Thor, over adb only (docs/gaming-lineage/thormenu.md, "Bring-up"): is it installed where the key
# handler's overlay says, privileged and persistent, its permissions granted, its process up in platform_app, its
# overlays on, the key handler loaded by system_server, hypnos-hwd answering, and no crash, safe mode or SELinux
# denial in the log. Prints PASS / FAIL / WARN per item and writes one file to paste into an issue.
#
#   tools/gaming-lineage/bringup/thormenu.sh [-s SERIAL] [-o REPORT] [--press]
#     -s SERIAL   the device (adb -s); default: adb's only device
#     -o REPORT   the report's path (default ./thormenu-bringup-<device>-<UTC time>.txt)
#     --press     also press the Thor key (KEYCODE_F24, as system_server would get it) and look for the menu's window,
#                 then press it again to close it. Changes what is on screen: off unless asked.
#   ADB=<path>    the adb to use (tests: a fake that plays recorded output)
#
# Exit status: 0 every item passed (WARNs allowed), 1 at least one FAIL, 2 no device or bad options.
# POSIX sh; needs only adb, sed, grep, awk on the PC. Run by the round's runner, or alone.
set -u
ADB=${ADB:-adb}
PKG=org.hypnos.thormenu
APK=/system_ext/priv-app/ThorMenu/ThorMenu.apk
OVERLAYS="org.hypnos.thormenu.overlay.lineage org.hypnos.thormenu.overlay.framework"
here=$(cd "$(dirname "$0")" && pwd)
manifest=$here/../../../android/thormenu/AndroidManifest.xml
serial=""
report=""
press=0
while [ $# -gt 0 ]; do
	case "$1" in
		-s) [ $# -ge 2 ] || { echo "thormenu.sh: -s needs a serial" >&2; exit 2; }; serial=$2; shift 2 ;;
		-o) [ $# -ge 2 ] || { echo "thormenu.sh: -o needs a path" >&2; exit 2; }; report=$2; shift 2 ;;
		--press) press=1; shift ;;
		-h|--help) sed -n '2,15p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
		*) echo "thormenu.sh: unknown option $1" >&2; exit 2 ;;
	esac
done

tmp=$(mktemp -d "${TMPDIR:-/tmp}/thormenu-bringup.XXXXXX") || exit 2
trap 'rm -rf "$tmp"' EXIT
trap 'exit 130' INT TERM

# adb, its \r taken out (older adb's shell gives CRLF)
a() { if [ -n "$serial" ]; then "$ADB" -s "$serial" "$@"; else "$ADB" "$@"; fi; }
sh_() { a shell "$@" 2>&1 | tr -d '\r'; }

fails=0
warns=0
passes=0
: > "$tmp/results"
say() { # say PASS|FAIL|WARN item detail
	printf '%-4s  %-22s %s\n' "$1" "$2" "$3" | tee -a "$tmp/results"
	case $1 in FAIL) fails=$((fails + 1)) ;; WARN) warns=$((warns + 1)) ;; PASS) passes=$((passes + 1)) ;; esac
}

# ---- the device ----------------------------------------------------------------------------------------------------
state=$(a get-state 2>/dev/null | tr -d '\r')
prop() { sh_ getprop "$1" | head -n 1; }
if [ "$state" = device ]; then
	device=$(prop ro.product.device)
	fingerprint=$(prop ro.build.fingerprint)
	lineage=$(prop ro.lineage.version)
	edition=$(prop ro.hypnos.edition)
else
	device=none fingerprint="" lineage="" edition=""
fi
[ -n "$report" ] || report=./thormenu-bringup-${device:-unknown}-$(date -u +%Y%m%d-%H%M%S).txt

write_report() {
	{
		echo "ThorMenu bring-up report (tools/gaming-lineage/bringup/thormenu.sh)"
		echo "date:        $(date -u '+%Y-%m-%d %H:%M:%S UTC')"
		echo "device:      ${device:-?} ${serial:+(serial $serial)}"
		echo "build:       ${fingerprint:-?}"
		echo "lineage:     ${lineage:-?}   edition: ${edition:-?}"
		echo "result:      $passes passed, $fails failed, $warns warnings"
		echo
		cat "$tmp/results"
		for f in package logcat-excerpt overlays; do
			[ -s "$tmp/$f.txt" ] || continue
			echo
			echo "---- $f ----"
			cat "$tmp/$f.txt"
		done
	} > "$report"
	echo "report: $report"
}

if [ "$state" != device ]; then
	say FAIL device "no device (adb get-state: ${state:-nothing}); plug the Thor in, allow USB debugging"
	write_report
	exit 2
fi
say PASS device "${device} ${lineage:+LineageOS $lineage}"

# ---- installed, privileged, persistent -----------------------------------------------------------------------------
path=$(sh_ pm path "$PKG" | sed -n 's/^package://p' | head -n 1)
if [ "$path" = "$APK" ]; then
	say PASS installed "$APK (the key handler's overlay names this path)"
elif [ -n "$path" ]; then
	say FAIL installed "at $path, not $APK: system_server's key handler is loaded from $APK (overlay/lineage)"
else
	say FAIL installed "pm path $PKG: not installed (is ThorMenu in PRODUCT_PACKAGES? android/product/gaming/thormenu.mk)"
fi

sh_ dumpsys package "$PKG" > "$tmp/dumpsys" 2>&1
flags=$(grep -m 1 ' pkgFlags=\[' "$tmp/dumpsys" | sed 's/.*pkgFlags=\[ *//; s/ *\].*//')
private=$(grep -m 1 ' privateFlags=\[' "$tmp/dumpsys" | sed 's/.*privateFlags=\[ *//; s/ *\].*//')
version=$(grep -m 1 'versionName=' "$tmp/dumpsys" | sed 's/.*versionName=//')
{ echo "versionName=$version"; echo "pkgFlags=[ $flags ]"; echo "privateFlags=[ $private ]"; } > "$tmp/package.txt"
has() { case " $1 " in *" $2 "*) return 0 ;; esac; return 1; }
if has "$private" PRIVILEGED && has "$flags" SYSTEM; then
	say PASS privileged "a privileged system app${version:+ (version $version)}"
else
	say FAIL privileged "flags [$flags] [$private]: not a privileged system app (Android.bp: privileged: true)"
fi
if has "$flags" PERSISTENT; then
	say PASS persistent "started at boot, restarted if it dies"
else
	say FAIL persistent "no PERSISTENT flag: the key may wait for a process to start (android:persistent needs a system app)"
fi

# ---- permissions -----------------------------------------------------------------------------------------------------
# (the manifest's list when the repository is here; else the ones the menu can't work without)
if [ -f "$manifest" ]; then
	perms=$(sed -n 's/.*<uses-permission android:name="\([^"]*\)".*/\1/p' "$manifest")
else
	perms="android.permission.REAL_GET_TASKS android.permission.START_ACTIVITIES_FROM_BACKGROUND
android.permission.CONTROL_DEVICE_STATE android.permission.CONTROL_DISPLAY_BRIGHTNESS android.permission.INJECT_EVENTS
android.permission.WRITE_SECURE_SETTINGS android.permission.SYSTEM_ALERT_WINDOW android.permission.POST_NOTIFICATIONS"
fi
missing=""
nperms=0
for p in $perms; do
	nperms=$((nperms + 1))
	if grep -q "^ *$p: granted=true" "$tmp/dumpsys"; then
		echo "$p: granted" >> "$tmp/package.txt"
	else
		missing="$missing ${p#android.permission.}"
		echo "$p: NOT granted" >> "$tmp/package.txt"
	fi
done
if [ -z "$missing" ]; then
	say PASS permissions "all $nperms granted"
else
	say FAIL permissions "not granted:$missing (privapp-permissions-org.hypnos.thormenu.xml, the platform key)"
fi

# ---- running -------------------------------------------------------------------------------------------------------
pid=$(sh_ pidof "$PKG" | awk '{ print $1 }')
if [ -n "$pid" ] && [ "$pid" -gt 0 ] 2>/dev/null; then
	say PASS running "pid $pid"
	label=$(sh_ ps -A -Z | awk -v p="$PKG" '$NF == p { print $1; exit }')
	case $label in
		*:platform_app:*) say PASS selinux "$label" ;;
		"") say WARN selinux "its label not found in ps -A -Z" ;;
		*) say FAIL selinux "$label, not platform_app (seapp_contexts: platform-signed, no shared user id)" ;;
	esac
else
	say FAIL running "no process $PKG (a persistent app is always up: look for a crash below)"
fi

# ---- overlays and the key handler ------------------------------------------------------------------------------------
sh_ cmd overlay list > "$tmp/overlays-all"
: > "$tmp/overlays.txt"
for o in $OVERLAYS; do
	line=$(grep -F " $o" "$tmp/overlays-all" | head -n 1)
	echo "${line:-(missing) $o}" >> "$tmp/overlays.txt"
	case $line in
		*"[x]"*) say PASS "overlay ${o##*.}" "$o enabled" ;;
		"") say FAIL "overlay ${o##*.}" "$o not installed (Android.bp required: ThorMenu${o##*.}Overlay)" ;;
		*) say FAIL "overlay ${o##*.}" "$o not enabled: $line" ;;
	esac
done
libs=$(sh_ cmd overlay lookup lineageos.platform lineageos.platform:array/config_deviceKeyHandlerLibs)
echo "config_deviceKeyHandlerLibs: $libs" >> "$tmp/overlays.txt"
case $libs in
	*"$APK"*) say PASS "key handler config" "config_deviceKeyHandlerLibs names $APK" ;;
	""|*rror*|*"not found"*|*"No "*) say WARN "key handler config" "overlay lookup gave nothing for arrays here; see the log check below" ;;
	*) say FAIL "key handler config" "config_deviceKeyHandlerLibs doesn't name $APK: $libs" ;;
esac

# ---- the log ---------------------------------------------------------------------------------------------------------
a logcat -d -b main,system,crash 2>&1 | tr -d '\r' > "$tmp/logcat"
lines=$(wc -l < "$tmp/logcat" | tr -d ' ')
grep -E 'ThorMenu|hypnos-hwd|device key handler|avc: denied.*(platform_app|hypnos)' "$tmp/logcat" | tail -n 200 > "$tmp/logcat-excerpt.txt"
if grep -q 'Could not instantiate device key handler.*ThorMenu' "$tmp/logcat"; then
	say FAIL "key handler" "system_server couldn't load it: $(grep -m 1 'Could not instantiate device key handler' "$tmp/logcat" | cut -c1-160)"
elif grep -q 'ThorMenuKey.*key handler failed' "$tmp/logcat"; then
	say FAIL "key handler" "loaded, then failed (keys pass through; hwd's route opens the menu): see ThorMenuKey"
else
	say PASS "key handler" "no load or run failure in $lines log lines"
fi
if grep -q 'ThorMenu.*hwd: subscribed' "$tmp/logcat"; then
	say PASS hwd "ThorMenu subscribed to hypnos-hwd"
elif grep -q 'ThorMenu.*hwd: .*trying again' "$tmp/logcat"; then
	say FAIL hwd "hypnos-hwd isn't answering: $(grep -m 1 'ThorMenu.*hwd: .*trying again' "$tmp/logcat" | sed 's/.*hwd: //' | cut -c1-120)"
else
	say WARN hwd "no hwd line in the log (rotated away? run right after a boot)"
fi
socket=$(sh_ ls -lZ /dev/socket/hypnos-hwd)
case $socket in
	*hypnos_hwd_socket*) say PASS "hwd socket" "/dev/socket/hypnos-hwd (hypnos_hwd_socket)" ;;
	*"No such file"*|"") say FAIL "hwd socket" "/dev/socket/hypnos-hwd missing (hypnos-hwd not started: getprop init.svc.hypnos-hwd)" ;;
	*) say WARN "hwd socket" "label: $socket" ;;
esac
crashes=$(grep -c 'ThorMenuCrash.*ThorMenu crashed on thread' "$tmp/logcat")
fatal=$(grep -c "Process: $PKG" "$tmp/logcat")
if [ "$crashes" -gt 0 ] || [ "$fatal" -gt 0 ]; then
	say FAIL crashes "$crashes crash(es) under ThorMenuCrash, $fatal FATAL EXCEPTION(s): $(grep -m 1 'ThorMenu crashed on thread' "$tmp/logcat" | sed 's/.*ThorMenu crashed/ThorMenu crashed/' | cut -c1-200)"
else
	say PASS crashes "none in the log"
fi
if grep -q 'ThorMenuCrash.*safe mode (only the essentials)' "$tmp/logcat"; then
	say FAIL "safe mode" "ThorMenu started in safe mode (two crashes in a minute): the crashes above"
else
	say PASS "safe mode" "a normal start"
fi
caught=$(grep -c 'ThorMenuCrash.*caught in ' "$tmp/logcat")
partial=$(grep -c "ThorMenuCrash.*caught in the start's part" "$tmp/logcat")
if [ "$partial" -gt 0 ]; then
	say FAIL "start-up parts" "$partial part(s) didn't start: $(grep "caught in the start's part" "$tmp/logcat" | sed "s/.*the start's part \([^,]*\),.*/\1/" | sort -u | tr '\n' ' ')"
elif [ "$caught" -gt 0 ]; then
	say WARN "caught errors" "$caught caught and survived (ThorMenuCrash 'caught in'): worth a look"
else
	say PASS "start-up parts" "every part started"
fi
avc=$(grep -c 'avc: denied.*scontext=u:r:platform_app' "$tmp/logcat")
avc_hwd=$(grep -c 'avc: denied.*hypnos' "$tmp/logcat")
if [ "$avc_hwd" -gt 0 ]; then
	say FAIL selinux-denials "$avc_hwd denial(s) naming hypnos: $(grep -m 1 'avc: denied.*hypnos' "$tmp/logcat" | sed 's/.*avc: //' | cut -c1-160)"
elif [ "$avc" -gt 0 ]; then
	say WARN selinux-denials "$avc platform_app denial(s), none naming hypnos (another platform app's?)"
else
	say PASS selinux-denials "none for platform_app"
fi

# ---- the key, pressed (asked for) --------------------------------------------------------------------------------------
if [ $press = 1 ]; then
	sh_ input keyevent KEYCODE_F24 > /dev/null
	sleep 1
	win=$(sh_ dumpsys window windows | grep -E 'MenuActivity|ThorMenu\}|Window\{[^}]* ThorMenu' | head -n 1)
	if [ -n "$win" ]; then
		say PASS "key opens menu" "$(echo "$win" | sed 's/^ *//' | cut -c1-120)"
		sh_ input keyevent KEYCODE_F24 > /dev/null
	else
		say FAIL "key opens menu" "KEYCODE_F24 pressed: no ThorMenu window (key handler? the broadcast? see the log)"
	fi
fi

echo "== $passes passed, $fails failed, $warns warnings"
write_report
[ "$fails" -eq 0 ]
