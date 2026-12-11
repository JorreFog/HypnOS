# HypnOS bring-up kit: what every area's script shares (POSIX sh, sourced). docs/gaming-lineage/bringup.md.
#
#   ADB        the adb command, with -s <serial> if several devices are attached (run.sh sets it); tests set it to a
#              fake adb that answers from recorded output
#   BRINGUP_DIR  the run's folder: what is read once for every area (getprop.txt, logcat.txt, ...) and each area's
#              evidence (<area>.evidence); made by run.sh, or by an area's script run on its own
#
# An area's script prints one line per item, "PASS|FAIL|WARN|SKIP  <area>.<item>  <what was seen>", with item(), and
# what a person reading an issue needs beyond that line (the log lines, a dumpsys excerpt) with evidence().

: "${ADB:=adb}"

# the run's folder (made if the script runs on its own)
bringup_dir() {
	if [ -z "${BRINGUP_DIR:-}" ]; then
		BRINGUP_DIR=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-bringup.XXXXXX") || exit 2
		export BRINGUP_DIR
	fi
}

# adb_sh CMD...: a shell command on the device, its output (stderr dropped: a missing tool is an empty answer)
adb_sh() {
	# shellcheck disable=SC2086
	$ADB shell "$@" 2>/dev/null | tr -d '\r'
}

# capture NAME CMD...: CMD's output kept as $BRINGUP_DIR/NAME.txt, read from the device once per run; prints the path
capture() {
	_cap=$1
	shift
	bringup_dir
	_capf=$BRINGUP_DIR/$_cap.txt
	[ -f "$_capf" ] || adb_sh "$@" > "$_capf"
	echo "$_capf"
}

# the device's properties (one getprop for the whole run) and one of them: prop KEY
props() { capture getprop getprop; }
prop() {
	sed -n "s/^\[$1\]: \[\(.*\)\]\$/\1/p" "$(props)" | head -n 1
}

# the log so far, once per run (main, system and crash buffers; -d: dump and stop)
logcat_file() { capture logcat logcat -d -b main,system,crash -v brief; }

# item STATUS AREA.ITEM WHAT: one result line (and counted in $BRINGUP_DIR/results)
item() {
	bringup_dir
	printf '%-5s %-40s %s\n' "$1" "$2" "$3"
	printf '%s %s\n' "$1" "$2" >> "$BRINGUP_DIR/results"
}

# evidence AREA TITLE: stdin kept for the report under TITLE (at most 60 lines each)
evidence() {
	bringup_dir
	{
		echo "--- $2"
		head -n 60
	} >> "$BRINGUP_DIR/$1.evidence"
}

# the device answers at all (an area's script run on its own checks it too)
device_ok() {
	st=$($ADB get-state 2>/dev/null | tr -d '\r')
	[ "$st" = device ]
}

# dumpsys package PKG's install permission PERM: "true", "false" or "" (not there)
granted() {
	sed -n "s/^ *$2: granted=\([a-z]*\).*/\1/p" "$1" | head -n 1
}

# follow REGEX FILE: the log lines matching REGEX (awk's), each with the exception and stack lines after it from the
# same tag and process (a logged Throwable), at most 30 each. (REGEX reaches awk through the environment: awk -v
# would read its backslashes as escapes, and gawk turns "\(" into a group's "(", so nothing matched there)
follow() {
	FOLLOW_PAT=$1 awk '
		BEGIN { pat = ENVIRON["FOLLOW_PAT"] }
		on && index($0, pre) == 1 && n < 30 {
			m = substr($0, length(pre) + 1)
			if (m ~ /^[ \t]*(at |Caused by|\.\.\. [0-9]+ more)/ || m ~ /^ *[A-Za-z0-9_.$]+(Exception|Error)(: |$)/) { print; n++; next }
		}
		{ on = 0 }
		$0 ~ pat { print; on = 1; n = 0; pre = substr($0, 1, index($0, "):") + 1) }
	' "$2"
}
