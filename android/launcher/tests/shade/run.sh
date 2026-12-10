#!/bin/sh
# The bottom screen's notifications listener and player through their lifecycle (ShadeLifeTest): the real Notices,
# Media, Shade, Safe and Prefs against stand-ins of the Android classes they call (shim/, stand/), every thread played by
# the test's own (a Looper is a queue it drains). A JDK 17+ is all it needs.  sh android/launcher/tests/shade/run.sh [src-dir]
# (src-dir: another copy of src/main/java/org/hypnos/launcher, e.g. an older one, to see these checks fail on it)
set -e
here=$(cd "$(dirname "$0")" && pwd)
src=${1:-$here/../../src/main/java/org/hypnos/launcher}
out=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-shade-tests.XXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 130' INT TERM
javac --release 17 -nowarn -d "$out" $(find "$here/shim" "$here/stand" -name '*.java') \
	"$src/Notices.java" "$src/Media.java" "$src/Shade.java" "$src/Safe.java" "$src/Prefs.java"
java -cp "$out" org.hypnos.launcher.ShadeLifeTest "$src"
