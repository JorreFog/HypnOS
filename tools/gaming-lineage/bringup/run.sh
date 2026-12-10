#!/bin/sh
# HypnOS bring-up kit: checks a Thor running HypnOS over adb, area by area, and writes one report to paste into an
# issue (docs/gaming-lineage/bringup.md). adb only, POSIX sh; nothing is changed on the device.
#
#   sh tools/gaming-lineage/bringup/run.sh [-s SERIAL] [-o REPORT] [AREA...]
#     -s SERIAL   the device, when several are attached (adb devices)
#     -o REPORT   where the report goes (default: ./hypnos-bringup-<date>.txt)
#     AREA        only these areas (default: every <area>.sh beside this script: top, bottom, menu, then the rest)
#
# Each area's script prints "PASS|FAIL|WARN|SKIP  <area>.<item>  <what was seen>" lines and keeps the evidence a
# reader needs (log lines, dumpsys excerpts). The report is: the device and its build, every area's lines, the
# evidence, the counts. Exit status: 0 nothing failed, 1 something failed, 2 no device or bad options.
# An area's script of its own (one that doesn't read lib.sh: bottom.sh) is called as it is run alone,
#   <area>.sh [-s SERIAL] -o <its report>   (exit 0 passed, 1 a FAIL, 2 no device or bad options)
# with ADB as given (never with -s in it, behind one path); its PASS/WARN/FAIL lines are counted with the others and its report is
# that area's evidence.
here=$(cd "$(dirname "$0")" && pwd)
serial=""
report=""
while [ $# -gt 0 ]; do
	case $1 in
		-s) [ $# -ge 2 ] || { echo "run.sh: -s needs a serial" >&2; exit 2; }; serial=$2; shift 2 ;;
		-o) [ $# -ge 2 ] || { echo "run.sh: -o needs a file" >&2; exit 2; }; report=$2; shift 2 ;;
		-h|--help) sed -n '2,/^here=/p' "$0" | sed '$d'; exit 0 ;;
		-*) echo "run.sh: unknown option $1" >&2; exit 2 ;;
		*) break ;;
	esac
done
: "${ADB:=adb}"
# (the adb as given, for an area of its own: it takes -s itself)
adb_given=$ADB
[ -n "$serial" ] && ADB="$ADB -s $serial"
export ADB
[ -n "$report" ] || report=./hypnos-bringup-$(date +%Y%m%d-%H%M%S).txt

# the areas: those asked for, else every script here but this one and lib.sh, top, bottom and menu first
if [ $# -gt 0 ]; then
	areas=$*
else
	areas=""
	for a in top bottom menu; do [ -f "$here/$a.sh" ] && areas="$areas $a"; done
	for f in "$here"/*.sh; do
		a=$(basename "$f" .sh)
		case " run lib top bottom menu " in *" $a "*) continue ;; esac
		areas="$areas $a"
	done
fi
for a in $areas; do
	[ -f "$here/$a.sh" ] || { echo "run.sh: no area $a ($here/$a.sh)" >&2; exit 2; }
done

BRINGUP_DIR=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-bringup.XXXXXX") || exit 2
export BRINGUP_DIR
trap 'rm -rf "$BRINGUP_DIR"' EXIT
trap 'exit 130' INT TERM
# (an area of its own runs "$ADB" as one word: the adb as given, words and all, behind one script's path)
printf '#!/bin/sh\nexec %s "$@"\n' "$adb_given" > "$BRINGUP_DIR/adb"
chmod +x "$BRINGUP_DIR/adb"
# shellcheck source=lib.sh
. "$here/lib.sh"

if ! device_ok; then
	echo "run.sh: no device answers adb ($ADB get-state); is USB debugging on, and the device authorised?" >&2
	exit 2
fi

{
	echo "HypnOS bring-up report"
	echo "date:        $(date -u '+%Y-%m-%d %H:%M UTC')"
	echo "device:      $(prop ro.product.manufacturer) $(prop ro.product.model) ($(prop ro.product.device))"
	echo "build:       $(prop ro.build.fingerprint)"
	echo "HypnOS:      $(prop ro.hypnos.product) $(prop ro.hypnos.edition), LineageOS $(prop ro.lineage.display.version)"
	echo "type:        $(prop ro.build.type), SELinux $(adb_sh getenforce), kernel $(adb_sh uname -r)"
	echo "uptime:      $(adb_sh uptime | sed 's/^ *//')"
	echo "kit:         $(git -C "$here" rev-parse --short HEAD 2>/dev/null || echo "not a git checkout")"
	echo
} > "$BRINGUP_DIR/head"

for a in $areas; do
	echo "== $a"
	if grep -q 'lib\.sh' "$here/$a.sh"; then
		sh "$here/$a.sh" | tee "$BRINGUP_DIR/$a.lines"
	else
		# (an area of its own: its options, its report as the evidence, its exit status read)
		if [ -n "$serial" ]; then ADB=$BRINGUP_DIR/adb sh "$here/$a.sh" -s "$serial" -o "$BRINGUP_DIR/$a.evidence" > "$BRINGUP_DIR/$a.out" 2>&1
		else ADB=$BRINGUP_DIR/adb sh "$here/$a.sh" -o "$BRINGUP_DIR/$a.evidence" > "$BRINGUP_DIR/$a.out" 2>&1; fi
		rc=$?
		# (its lines in the kit's layout, each item named by its area: "PASS  installed  ..." is bottom.installed)
		grep -E '^(PASS|WARN|FAIL|SKIP) ' "$BRINGUP_DIR/$a.out" |
			awk -v a="$a" '{ st = $1; it = $2; sub(/^[A-Z]+ +[^ ]+ */, ""); printf "%-5s %-40s %s\n", st, a "." it, $0 }' > "$BRINGUP_DIR/$a.lines"
		case $rc in
			0) ;;
			1) grep -q '^FAIL ' "$BRINGUP_DIR/$a.lines" ||
				printf '%-5s %-40s %s\n' FAIL "$a.status" "its script said a check failed (exit 1)" >> "$BRINGUP_DIR/$a.lines" ;;
			*) printf '%-5s %-40s %s\n' FAIL "$a.run" "its script stopped (exit $rc): $(grep -v -E '^(PASS|WARN|FAIL|SKIP) ' "$BRINGUP_DIR/$a.out" | head -n 1)" \
				>> "$BRINGUP_DIR/$a.lines" ;;
		esac
		cat "$BRINGUP_DIR/$a.lines"
		cat "$BRINGUP_DIR/$a.lines" >> "$BRINGUP_DIR/results"
	fi
	echo
done

pass=$(grep -c '^PASS ' "$BRINGUP_DIR/results" 2>/dev/null)
fail=$(grep -c '^FAIL ' "$BRINGUP_DIR/results" 2>/dev/null)
warn=$(grep -c '^WARN ' "$BRINGUP_DIR/results" 2>/dev/null)
skip=$(grep -c '^SKIP ' "$BRINGUP_DIR/results" 2>/dev/null)
counts="${pass:-0} passed, ${fail:-0} failed, ${warn:-0} warnings, ${skip:-0} skipped"
{
	cat "$BRINGUP_DIR/head"
	for a in $areas; do
		echo "== $a"
		cat "$BRINGUP_DIR/$a.lines" 2>/dev/null
		echo
	done
	echo "== $counts"
	for a in $areas; do
		[ -s "$BRINGUP_DIR/$a.evidence" ] || continue
		echo
		echo "== evidence: $a"
		cat "$BRINGUP_DIR/$a.evidence"
	done
} > "$report"
echo "== $counts"
echo "report: $report (paste it into the issue)"
[ "${fail:-0}" = 0 ]
