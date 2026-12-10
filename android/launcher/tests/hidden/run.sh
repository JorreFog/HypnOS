#!/bin/sh
# The bottom screen's system calls when the system says no (HiddenApiTest): Switcher, Moves, TaskWatch and Apps, the
# real sources, against stand-ins of the Android classes they call (shim/, stand/), in three builds of the platform's
# hidden task calls: absent (none on the class path), refused (SecurityException) and broken (ExceptionInInitializerError).
# A JDK 17+ is all it needs.  sh android/launcher/tests/hidden/run.sh [src-dir]
# (src-dir: another copy of src/main/java/org/hypnos/launcher, e.g. an older one, to see these checks fail on it)
set -e
here=$(cd "$(dirname "$0")" && pwd)
src=${1:-$here/../../src/main/java/org/hypnos/launcher}
out=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-hidden-tests.XXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 130' INT TERM
mkdir -p "$out/base" "$out/refused" "$out/broken"
javac --release 17 -nowarn -d "$out/base" $(find "$here/shim" "$here/stand" -name '*.java') \
	"$src/Switcher.java" "$src/Moves.java" "$src/TaskWatch.java" "$src/Apps.java" "$src/Lru.java" "$src/TaskRules.java" "$src/BackKey.java"
for v in refused broken; do
	javac --release 17 -nowarn -cp "$out/base" -d "$out/$v" $(find "$here/$v" -name '*.java')
done
java -cp "$out/base" org.hypnos.launcher.HiddenApiTest absent "$src"
java -cp "$out/base:$out/refused" org.hypnos.launcher.HiddenApiTest refused
java -cp "$out/base:$out/broken" org.hypnos.launcher.HiddenApiTest broken
