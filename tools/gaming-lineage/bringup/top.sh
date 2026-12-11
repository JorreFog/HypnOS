#!/bin/sh
# HypnOS bring-up, the top screen's area: HypnosLauncher (org.hypnos.launcher) as a whole and its top screen, and the
# home/boot pieces (android/homeboot: the boot animation, the first run's helper, the overlays, the navigation bar).
# adb only; run by run.sh, or on its own:  sh tools/gaming-lineage/bringup/top.sh   (ADB="adb -s SERIAL" for one of several)
# One line per item: PASS, FAIL, WARN (works, but not as meant; read the evidence) or SKIP. docs/gaming-lineage/bringup.md.
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=lib.sh
. "$here/lib.sh"
bringup_dir
A=top
PKG=org.hypnos.launcher

if ! device_ok; then
	item FAIL $A.device "no device answers adb (adb devices; ADB=\"adb -s SERIAL\" for one of several)"
	exit 1
fi

# ---- installed, where, privileged, persistent ------------------------------------------------------------------------
path=$(adb_sh pm path $PKG | sed -n 's/^package://p' | head -n 1)
dump=$(capture launcher-package dumpsys package $PKG)
if [ -z "$path" ]; then
	item FAIL $A.installed "$PKG is not installed (HYPNOS_LAUNCHER=hypnos? android/product/gaming/launcher.mk)"
	exit 1
fi
case $path in
	/system_ext/priv-app/*) item PASS $A.installed "$path" ;;
	*) item FAIL $A.installed "$path (expected /system_ext/priv-app/HypnosLauncher: an update over the image, or another build)" ;;
esac
priv=$(sed -n 's/^ *privateFlags=\[ *\(.*[^ ]\) *\]/\1/p' "$dump" | head -n 1)
flags=$(sed -n 's/^ *pkgFlags=\[ *\(.*[^ ]\) *\]/\1/p' "$dump" | head -n 1)
case " $priv " in
	*" PRIVILEGED "*) item PASS $A.privileged "privateFlags has PRIVILEGED" ;;
	*) item FAIL $A.privileged "not privileged (privateFlags: ${priv:-none read}): its privileged permissions are never granted" ;;
esac
case " $flags " in
	*" PERSISTENT "*) item PASS $A.persistent "pkgFlags has PERSISTENT" ;;
	*) item WARN $A.persistent "not persistent (pkgFlags: ${flags:-none read}): Android may end it behind a game" ;;
esac
ver=$(sed -n 's/^ *versionName=//p' "$dump" | head -n 1)
[ -n "$ver" ] && echo "versionName=$ver codePath=$path" | evidence $A "the launcher's package"

# ---- its permissions: every one the manifest asks for (tests/test-bringup.sh keeps this list equal to it) ------------
# READ_EXTERNAL_STORAGE (maxSdkVersion 32) is never asked for on the Thor, so it is not here
PERMS="android.permission.MANAGE_EXTERNAL_STORAGE android.permission.REAL_GET_TASKS android.permission.START_TASKS_FROM_RECENTS
android.permission.REORDER_TASKS android.permission.REMOVE_TASKS android.permission.READ_FRAME_BUFFER
android.permission.START_ACTIVITIES_FROM_BACKGROUND android.permission.SYSTEM_ALERT_WINDOW android.permission.INTERNAL_SYSTEM_WINDOW
android.permission.MONITOR_INPUT android.permission.MANAGE_ACTIVITY_TASKS android.permission.QUERY_ALL_PACKAGES
android.permission.ACCESS_NETWORK_STATE android.permission.ACCESS_WIFI_STATE org.hypnos.permission.FIRSTRUN
org.hypnos.permission.BACKUP android.permission.CHANGE_WIFI_STATE android.permission.NETWORK_SETTINGS
android.permission.WRITE_SETTINGS android.permission.MANAGE_NOTIFICATION_LISTENERS android.permission.BLUETOOTH_CONNECT
android.permission.BLUETOOTH_PRIVILEGED"
missing=""
n=0
for p in $PERMS; do
	n=$((n + 1))
	g=$(granted "$dump" "$p")
	[ "$g" = true ] || missing="$missing ${p#android.permission.}${g:+=$g}"
done
if [ -z "$missing" ]; then
	item PASS $A.permissions "all $n granted"
else
	item FAIL $A.permissions "not granted:$missing"
	sed -n '/install permissions:/,/^ *[a-zA-Z ]*:$/p' "$dump" | evidence $A "install permissions (dumpsys package $PKG)"
fi
# the platform's signature: the signature-only permissions above are granted only to a platform-signed app
case $(granted "$dump" android.permission.INTERNAL_SYSTEM_WINDOW)$(granted "$dump" android.permission.READ_FRAME_BUFFER) in
	truetrue) item PASS $A.platform-signed "signature-only permissions granted" ;;
	*) item FAIL $A.platform-signed "INTERNAL_SYSTEM_WINDOW or READ_FRAME_BUFFER not granted: not signed with the platform key (Android.bp certificate)" ;;
esac
mode=$(adb_sh appops get $PKG MANAGE_EXTERNAL_STORAGE | sed -n 's/^MANAGE_EXTERNAL_STORAGE: \([a-z]*\).*/\1/p' | head -n 1)
case $mode in
	allow|default) item PASS $A.all-files "MANAGE_EXTERNAL_STORAGE app-op: $mode" ;;
	"") item WARN $A.all-files "the app-op couldn't be read (appops get $PKG MANAGE_EXTERNAL_STORAGE)" ;;
	*) item FAIL $A.all-files "MANAGE_EXTERNAL_STORAGE app-op: $mode: the games on the card can't be read (the top screen says so)" ;;
esac
pa=$(prop ro.control_privapp_permissions)
viol=$(grep -E 'not in privapp-permissions (allowlist|whitelist)|Signature\|privileged permissions not in privapp' "$(logcat_file)" | grep "$PKG")
if [ -n "$viol" ]; then
	item FAIL $A.privapp "privileged permissions missing from privapp-permissions-$PKG.xml (ro.control_privapp_permissions=${pa:-unset})"
	echo "$viol" | evidence $A "privapp allowlist violations"
else
	item PASS $A.privapp "no allowlist violation logged (ro.control_privapp_permissions=${pa:-unset})"
fi

# ---- HOME on the top screen ------------------------------------------------------------------------------------------
home=$(adb_sh cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -n 1)
case $home in
	$PKG/.HomeActivity|$PKG/$PKG.HomeActivity) item PASS $A.home-role "HOME resolves to $home" ;;
	*) item FAIL $A.home-role "HOME resolves to ${home:-nothing} (expected $PKG/.HomeActivity: another launcher left in, strip.mk)" ;;
esac
pid=$(adb_sh pidof $PKG | awk '{ print $1 }')
if [ -n "$pid" ]; then item PASS $A.running "pid $pid"; else item FAIL $A.running "no $PKG process"; fi
acts=$(capture activities dumpsys activity activities)
res=$(grep -E 'ResumedActivity|mFocusedApp' "$acts" | grep "$PKG/.HomeActivity" | head -n 1)
if [ -n "$res" ]; then
	item PASS $A.home-shown "HomeActivity resumed"
else
	item WARN $A.home-shown "HomeActivity not resumed now (a game in front, or the screen off)"
	grep -E 'ResumedActivity|mFocusedApp' "$acts" | evidence $A "what is resumed (dumpsys activity activities)"
fi

# ---- what the launcher logged: its start, the games, hwd, crashes, safe mode ----------------------------------------
log=$(logcat_file)
made=$(grep -E '^I/hypnos *\( *[0-9]+\): Home made in' "$log" | tail -n 1 | sed 's/.*Home made in \([0-9]*\) ms.*/\1/')
if [ -n "$made" ]; then
	if [ "$made" -le 500 ]; then item PASS $A.start "Home made in $made ms on the main thread"
	else item WARN $A.start "Home made in $made ms on the main thread (more than 500 ms: a cold start that feels slow)"; fi
else
	item WARN $A.start "no \"Home made in\" line in the log (the log rolled over since the start? adb logcat -c, then restart the launcher)"
fi
games=$(grep -E '^I/hypnos *\( *[0-9]+\): games in ' "$log" | tail -n 1 | sed 's/.*: games in //')
lib=$(grep -E '^I/hypnos *\( *[0-9]+\): library: ' "$log" | tail -n 1 | sed 's/.*: library: //')
if grep -qE '^E/hypnos *\( *[0-9]+\): reading the library failed' "$log"; then
	item FAIL $A.library "reading the games threw (the top screen says it couldn't read them)"
	follow '^E/hypnos *\( *[0-9]+\): reading the library failed' "$log" | evidence $A "the library's read"
elif [ -n "$lib" ]; then
	case $lib in
		"0 systems"*|*", 0 games"*) item WARN $A.library "$lib ($games): no games found, the top screen shows how to add them" ;;
		*) item PASS $A.library "$lib ($games)" ;;
	esac
else
	item WARN $A.library "no \"library:\" line in the log yet"
fi
fails=$(grep -E '^E/hypnos *\( *[0-9]+\): start: ' "$log" | sed 's/.*: start: //' | sort -u)
if [ -n "$fails" ]; then
	item FAIL $A.start-parts "a part of the start threw: $(echo "$fails" | head -n 1)"
	follow '^E/hypnos *\( *[0-9]+\): start: ' "$log" | evidence $A "the start's parts that failed"
else
	item PASS $A.start-parts "every part of the start started"
fi
# the storage: nearly full (Core.storageFull: the top screen's notice), the volumes not listed, a preference healed
full=$(grep -E '^W/hypnos *\( *[0-9]+\): (storage nearly full|the storage volumes couldn.t be listed|the preference )' "$log" | tail -n 1 | sed 's/^[^:]*: //')
case $full in
	"") item PASS $A.storage "no storage or preference trouble logged" ;;
	"storage nearly full"*) item WARN $A.storage "$full (the top screen's notice says play times can't be saved)" ;;
	*) item WARN $A.storage "$full" ;;
esac
if grep -qE '^I/hypnos *\( *[0-9]+\): hwd: subscribed' "$log"; then
	item PASS $A.hwd "subscribed to hypnos-hwd's Thor button"
elif [ -n "$(prop init.svc.hypnos-hwd)" ] || grep -qE 'hwd: .*trying again' "$log"; then
	item WARN $A.hwd "hypnos-hwd not reached: $(grep -E 'hwd: ' "$log" | tail -n 1 | sed 's/^[^:]*: //') (init.svc.hypnos-hwd=$(prop init.svc.hypnos-hwd))"
else
	item SKIP $A.hwd "ThorMenu owns the Thor button (the launcher doesn't listen)"
fi
crashes=$(grep -cE '^[EW]/hypnos-crash' "$log")
fatal=$(grep -A 1 -E 'FATAL EXCEPTION' "$log" | grep -c "Process: $PKG")
if grep -qE '^W/hypnos-crash *\( *[0-9]+\): safe mode' "$log"; then
	item FAIL $A.safe-mode "the launcher started in safe mode (two crashes within a minute): the reports follow"
elif [ "$crashes" -gt 0 ] || [ "$fatal" -gt 0 ]; then
	item FAIL $A.crashes "$fatal crash(es) of $PKG in the log"
else
	item PASS $A.crashes "no crash of $PKG in the log"
fi
if [ "$crashes" -gt 0 ] || [ "$fatal" -gt 0 ]; then
	grep -E '^[EW]/hypnos-crash' "$log" | tail -n 60 | evidence $A "the crash reports (logcat -s hypnos-crash)"
	# (the last report as kept on the device: readable with adb root)
	adb_sh cat /data/data/$PKG/files/last-crash.txt | head -n 40 | evidence $A "files/last-crash.txt (empty without adb root)"
fi
avc=$(grep -E 'avc: +denied' "$log" | grep -E "$PKG|hypnos" | sort -u)
if [ -n "$avc" ]; then
	item WARN $A.selinux "$(echo "$avc" | wc -l | tr -d ' ') SELinux denial(s) for the launcher (most are harmless; read them)"
	echo "$avc" | evidence $A "SELinux denials"
else
	item PASS $A.selinux "no SELinux denial for the launcher"
fi
hidden=$(grep -E 'Accessing hidden (method|field)' "$log" | grep "$PKG" | sed 's/.*Accessing hidden/Accessing hidden/' | sort -u)
[ -n "$hidden" ] && echo "$hidden" | evidence $A "hidden APIs reached (a platform-signed app is allowed them; each fails soft: launcher.md)"

# ---- home/boot ---------------------------------------------------------------------------------------------------------
anim=$(prop ro.product.bootanim.file)
played="service.bootanim.completed=$(prop service.bootanim.completed), init.svc.bootanim=$(prop init.svc.bootanim)"
case $anim in
	hypnos-bootanimation.zip)
		if [ -n "$(adb_sh ls /product/media/hypnos-bootanimation.zip)" ]; then
			item PASS $A.bootanimation "hypnos-bootanimation.zip in /product/media ($played)"
		else
			item FAIL $A.bootanimation "ro.product.bootanim.file names hypnos-bootanimation.zip but /product/media has none"
		fi ;;
	"") item SKIP $A.bootanimation "LineageOS's boot animation (HYPNOS_BOOTANIMATION is not short)" ;;
	*) item WARN $A.bootanimation "ro.product.bootanim.file=$anim" ;;
esac
case $(prop sys.boot_completed) in
	1) item PASS $A.boot-completed "sys.boot_completed=1" ;;
	*) item FAIL $A.boot-completed "sys.boot_completed is not 1: the boot hasn't finished" ;;
esac
nav=$(prop persist.hypnos.navbar)
keys=$(prop qemu.hw.mainkeys)
case $nav$keys in
	hidden1|shown0) item PASS $A.navbar "persist.hypnos.navbar=$nav, qemu.hw.mainkeys=$keys" ;;
	*) item WARN $A.navbar "persist.hypnos.navbar=${nav:-unset}, qemu.hw.mainkeys=${keys:-unset} (init.hypnos-homeboot.rc not run? its sepolicy?)" ;;
esac
fr=$(adb_sh pm path org.hypnos.firstrun | sed -n 's/^package://p' | head -n 1)
if [ -n "$fr" ]; then item PASS $A.firstrun-helper "$fr"
else item WARN $A.firstrun-helper "HypnosFirstRun not installed (HYPNOS_FIRSTRUN=false?): the first run can't change settings"; fi
ov=$(capture overlays cmd overlay list)
for o in org.hypnos.overlay.launcher.frameworks org.hypnos.overlay.homeboot.frameworks org.hypnos.overlay.homeboot.settingsprovider \
	org.hypnos.overlay.homeboot.lineagesdk org.hypnos.overlay.homeboot.lineagesettings; do
	l=$(grep -E "^ *\[.\] $o\$" "$ov" | head -n 1)
	short=${o#org.hypnos.overlay.}
	case $l in
		*"[x] $o") item PASS $A.overlay.$short "enabled" ;;
		"") item FAIL $A.overlay.$short "not installed (cmd overlay list)" ;;
		*) item WARN $A.overlay.$short "listed but not enabled: $l" ;;
	esac
done
exit 0
