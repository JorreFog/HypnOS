#!/bin/sh
# A recorded adb for the bring-up kit's host tests: answers each command the kit runs with a file of FAKE_ADB_DIR
# (output recorded from a device, or written as a device prints it). A command it has no file for fails as adb does,
# and is listed in FAKE_ADB_DIR's unanswered.log (when that is writable) so a test sees a command the kit added.
dir=${FAKE_ADB_DIR:?FAKE_ADB_DIR}
[ "${1:-}" = -s ] && shift 2
key=$*
case $key in
	get-state) f=state.txt ;;
	"shell getprop") f=getprop.txt ;;
	"shell pm path "*) f=pm-path.txt ;;
	"shell dumpsys package "*) f=dumpsys-package.txt ;;
	"shell pidof "*) f=pidof.txt ;;
	"shell cmd package resolve-activity"*SECONDARY_HOME*) f=resolve-secondary-home.txt ;;
	"shell dumpsys display") f=dumpsys-display.txt ;;
	"shell dumpsys activity activities") f=dumpsys-activities.txt ;;
	"shell dumpsys window windows") f=dumpsys-windows.txt ;;
	"shell cat /data/user/0/"*/files/last-crash.txt) f=last-crash.txt ;;
	"logcat -d -b crash"*) f=logcat-crash.txt ;;
	"logcat -d "*) f=logcat.txt ;;
	*) f= ;;
esac
if [ -n "$f" ] && [ -f "$dir/$f" ]; then cat "$dir/$f"; exit 0; fi
[ -n "${FAKE_ADB_LOG:-}" ] && echo "$key" >> "$FAKE_ADB_LOG"
[ "$key" = get-state ] && { echo "error: no devices/emulators found" >&2; exit 1; }
exit 1
