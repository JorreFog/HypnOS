#!/bin/sh
# ThorMenu's frame budget on a PC (a JDK 17+, no Android, no device), at a pessimistic scale: every Java process here
# runs pinned to one core (taskset -c 0) that a busy sibling process, started and stopped by this script, shares with
# it, so the menu gets about half a core, as it might next to a game that wants every core.
#   - tests/preview Perf: MenuView's onDraw and its input handling, frame by frame at 120 Hz: the menu opening (the
#     Thor key to its first frame, then the entrance), tab changes, focus moves, Extra dim's strength dragged by a
#     finger and stepped by the pad, and the exit. p50/p95/p99/worst a frame against 8.33 ms / 4; the first run (the
#     JIT compiling) apart, the spread of the runs' p99. Fails when a p99 is over the budget, when a dragged slider's
#     handle lags the finger, or a drag writes more than once a step.
#   - cold starts (PERF_COLD of them, default 5), each a fresh JVM from a fresh copy of the classes: the process's
#     start and the key to the first frame; the bytes an open allocates, the heap an open menu holds.
#   - tests/hud HudPerf: the in-game strip's frame and tick, and its polling over an hour.
#   OLD=<an older android/thormenu> measures it too with the same harness, interleaved in this run (before/after).
#   PERF_OUT=<dir>: each run's frame times as CSV there (perf-new.csv, perf-old.csv) and the log (perf.log).
#   PERF_REPS (default 20) runs a scenario; PERF_THROTTLE=0 runs unpinned, with no sibling.
# Host numbers, made to compare versions on one machine; the device's are measured on a Thor
# (docs/gaming-lineage/thormenu.md, "Performance").
#   sh android/thormenu/tests/perf.sh
set -eu
here=$(cd "$(dirname "$0")" && pwd)
new=$(cd "$here/.." && pwd)
REPS=${PERF_REPS:-20}
COLD=${PERF_COLD:-5}
work=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-perf.XXXXXX")
# (the environment's JAVA_TOOL_OPTIONS notices kept out of the output)
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS 2>/dev/null || true
busy=
cleanup() { [ -z "$busy" ] || kill "$busy" 2>/dev/null || true; rm -rf "$work"; }
trap cleanup EXIT
trap 'exit 130' INT TERM

# the harness (this tree's tests) over a tree's sources and words: $1 the tree, $2 where its classes go
build() {
	mkdir -p "$2/gen" "$2/preview" "$2/hud"
	java "$here/strings/GenR.java" "$1/res" "$2/gen" >/dev/null
	s=$1/src/org/hypnos/thormenu
	javac -nowarn --release 17 -d "$2/preview" $(find "$here/preview/shim" -name '*.java') \
		"$here/preview/org/hypnos/thormenu/Perf.java" "$here/preview/org/hypnos/thormenu/Preview.java" \
		"$here/preview/org/hypnos/thormenu/Probe.java" "$here/preview/org/hypnos/thormenu/HubPreview.java" \
		"$here/host/org/hypnos/thormenu/FakeHub.java" \
		"$s/MenuView.java" "$s/MenuNodes.java" "$s/Row.java" "$s/Options.java" "$s/Theme17.java" "$s/Shapes.java" \
		"$s/Confirm.java" "$s/PadArt.java" "$s/Guide.java" "$s/Remap.java" "$s/HubModel.java" "$s/Crash.java" "$s/Fit.java" "$s/Str.java" \
		"$s/MenuRows.java" "$s/HudModel.java" "$s/Inputs.java" "$s/ExtraDim.java" $(ls "$s/GameProfile.java" "$s/BatteryLeft.java" 2>/dev/null) \
		"$here/strings/HostStr.java" "$here/strings/Fonts.java" "$2/gen/org/hypnos/thormenu/R.java" 2>&1 | grep -v '^Note:' || true
	[ -f "$2/preview/org/hypnos/thormenu/Perf.class" ] || { echo "perf: $1 did not compile" >&2; exit 1; }
	javac -nowarn --release 17 -d "$2/hud" $(find "$here/hud/shim" -name '*.java') "$here/hud/org/hypnos/thormenu/HudPerf.java" \
		"$s/HudModel.java" "$s/HudView.java" "$s/Theme17.java" "$s/Str.java" \
		"$here/strings/HostStr.java" "$here/strings/Fonts.java" "$2/gen/org/hypnos/thormenu/R.java"
}

build "$new" "$work/new"
trees="new"
if [ -n "${OLD:-}" ]; then
	old=$(cd "$OLD" && pwd)
	build "$old" "$work/old"
	trees="old new"
fi
root() { if [ "$1" = old ]; then echo "$old"; else echo "$new"; fi; }

pin=
if [ "${PERF_THROTTLE:-1}" = 1 ] && command -v taskset >/dev/null 2>&1; then
	pin="taskset -c 0"
	taskset -c 0 sh -c 'while :; do :; done' &
	busy=$!
	echo "== throttled: pinned to core 0, shared with a busy sibling (pid $busy)"
else
	echo "== not throttled"
fi
JAVA="java -XX:+UseSerialGC -Xmx512m -Djava.awt.headless=true"
log=/dev/null
[ -z "${PERF_OUT:-}" ] || { mkdir -p "$PERF_OUT"; log=$PERF_OUT/perf.log; : > "$log"; }
say() { echo "$@" | tee -a "$log"; }
status=0

for t in $trees; do
	say "== $t: MenuView frames ($(root "$t"))"
	csv=
	[ -z "${PERF_OUT:-}" ] || csv=$PERF_OUT/perf-$t.csv
	THORMENU_RES=$(root "$t")/res $pin $JAVA -cp "$work/$t/preview" org.hypnos.thormenu.Perf frames "$REPS" $csv \
		> "$work/$t.frames" 2>&1 || { [ "$t" = old ] || status=1; }
	tee -a "$log" < "$work/$t.frames"
done

# cold starts, interleaved (old, new, new without its warm-up, then again): the Thor key to the first frame must be
# under PERF_COLD_MS (default 40) at the median, with the warm-up ThorMenu's start does (MenuView.warm)
say "== cold starts (each a fresh JVM from a fresh copy of the classes): tree,ms words,ms rows,ms warm-up at start (-1: none),ms Thor key to first frame,ms next frame,bytes words,bytes rows,bytes warm-up,bytes open"
kinds="new new-nowarm"
[ -z "${OLD:-}" ] || kinds="old new new-nowarm"
: > "$work/cold.csv"
i=0
while [ "$i" -lt "$COLD" ]; do
	i=$((i + 1))
	for k in $kinds; do
		t=${k%-nowarm}
		flag=
		[ "$k" = "$t" ] || flag=-Dperf.nowarm=true
		rm -rf "$work/cold"
		cp -r "$work/$t/preview" "$work/cold"
		THORMENU_RES=$(root "$t")/res $pin $JAVA $flag -cp "$work/cold" org.hypnos.thormenu.Perf cold | sed "s/^cold,/$k,/" \
			| tee -a "$log" >> "$work/cold.csv"
	done
done
[ -z "${PERF_OUT:-}" ] || cp "$work/cold.csv" "$PERF_OUT/cold.csv"
for k in $kinds; do
	med=$(grep "^$k," "$work/cold.csv" | cut -d, -f5 | sort -n | awk '{ a[NR] = $1 } END { print a[int((NR + 1) / 2)] }')
	say "cold, $k: the Thor key to the first frame, median $med ms"
	if [ "$k" = new ] && awk -v m="$med" -v lim="${PERF_COLD_MS:-40}" 'BEGIN { exit !(m > lim) }'; then
		say "FAIL: the first press after a start takes $med ms to its first frame (over ${PERF_COLD_MS:-40})"
		status=1
	fi
done

for t in $trees; do
	say "== $t: memory"
	THORMENU_RES=$(root "$t")/res $pin $JAVA -cp "$work/$t/preview" org.hypnos.thormenu.Perf memory 2>&1 | tee -a "$log"
done

for t in $trees; do
	say "== $t: the in-game strip"
	THORMENU_RES=$(root "$t")/res $pin $JAVA -cp "$work/$t/hud" org.hypnos.thormenu.HudPerf "$REPS" > "$work/$t.hud" 2>&1 \
		|| { [ "$t" = old ] || status=1; }
	tee -a "$log" < "$work/$t.hud"
done
[ "$status" = 0 ] && say "perf: all within budget" || say "perf: FAILED"
exit "$status"
