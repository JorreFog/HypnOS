#!/bin/sh
# Host tests of the launcher's plain-Java model parts (Lru, TaskRules: what Apps and Switcher decide without Android).
# A JDK 17+ is all it needs. sh android/launcher/tests/java/run.sh
# With ANDROID_JAR=<platforms/android-NN/android.jar> it also compiles Apps.java and Switcher.java against that SDK
# (compile only: they need a device to run).
set -e
here=$(cd "$(dirname "$0")" && pwd)
src=$here/../../src/main/java/org/hypnos/launcher
# (a folder of its own for each run, removed at the end: parallel runs never collide)
out=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-launcher-java-tests.XXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 130' INT TERM
javac --release 17 -Xlint:all -Werror -d "$out" "$src/Lru.java" "$src/TaskRules.java" "$src/PlayClock.java" "$here/SwitcherRulesTest.java"
java -cp "$out" org.hypnos.launcher.SwitcherRulesTest
# the window gestures' recogniser and the tray (docs/gaming-lineage/gestures.md)
javac --release 17 -Xlint:all -Werror -d "$out" "$src/EdgeGesture.java" "$src/Tray.java" "$src/Screens.java" "$here/GestureTest.java"
java -cp "$out" org.hypnos.launcher.GestureTest "$src"
# Open at startup (AutoRules, AutoLaunch: parity row apps.auto_launch; docs/gaming-lineage/launcher.md)
javac --release 17 -Xlint:all -Werror -d "$out" "$src/AutoRules.java" "$here/AutoTest.java"
java -cp "$out" org.hypnos.launcher.AutoTest "$src"
# the bottom screen's notifications, quick settings and player, what they decide without Android (Shade)
javac --release 17 -Xlint:all -Werror -d "$out" "$src/Shade.java" "$here/ShadeTest.java"
java -cp "$out" org.hypnos.launcher.ShadeTest
# the shared input table (Input: the keyboard as the pad, the kinds of input for the hint bars, triggers, the wheel)
javac --release 17 -Xlint:all -Werror -d "$out" "$src/Input.java" "$here/InputTest.java"
java -cp "$out" org.hypnos.launcher.InputTest
# screen care for the AMOLED panels (Care: the chrome's orbit, the shift and the dim's idle times)
javac --release 17 -Xlint:all -Werror -d "$out" "$src/Care.java" "$here/CareTest.java"
java -cp "$out" org.hypnos.launcher.CareTest
# the crash guard and safe mode (Safe: two crashes within a minute, a corrupt or full crashes file, the guard's report)
javac --release 17 -Xlint:all -Werror -d "$out" "$src/Safe.java" "$here/SafeTest.java"
java -cp "$out" org.hypnos.launcher.SafeTest "$src"
# what the bottom screen's and the first run's activities register, each with what lets it go (Registrations)
javac --release 17 -Xlint:all -Werror -d "$out" "$here/Registrations.java"
java -cp "$out" org.hypnos.launcher.Registrations "$src/BottomActivity.java" "$src/FirstRunActivity.java" "$src/TaskWatch.java" \
	"$src/BottomView.java" "$src/FirstRunView.java" "$src/GestureView.java"
# the frame budget harness (Budget, used by preview.sh's timings): its quantiles, its squeeze and its check not blind.
# $budget pins the JVM to one core (taskset -c 0) where taskset exists; Budget.squeeze adds a busy sibling there
budget=; command -v taskset >/dev/null 2>&1 && budget="taskset -c 0"
javac --release 17 -Xlint:all -Werror -d "$out" "$here/Budget.java" "$here/BudgetTest.java"
$budget java -cp "$out" org.hypnos.launcher.BudgetTest
if [ -n "$ANDROID_JAR" ]; then
	mkdir -p "$out/android"
	javac --release 17 -Xlint:all -Xlint:-options -Werror -cp "$ANDROID_JAR" -d "$out/android" \
		"$src/Apps.java" "$src/Switcher.java" "$src/Lru.java" "$src/TaskRules.java"
	echo "Apps.java, Switcher.java: compile against $ANDROID_JAR"
fi
