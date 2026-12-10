#!/bin/sh
# The first run (docs/gaming-lineage/firstrun.md) on a PC (a JDK 17+, no Android, no device):
#   - FirstRun, the pages' state machine (tests/java/FirstRunTest): the order, Skip on every page, B back a page, what
#     A does on each row, the card's erase asked twice, the end reached once;
#   - FirstRunView, compiled as it is against the Java2D stand-ins (tests/preview/shim) and driven with the pad and by
#     touch (FirstRunPreview checks); onDraw allocates 0 bytes per frame and asks for no frame once settled (alloc,
#     under -Xint, with a control run that proves the count isn't blind); every text and surface pair 4.5:1 or more;
#   - FirstRunPreview robust: the pages at font scale 0.85 to 2.0 with long names, no words over words or off the screen;
#   - with ANDROID_JAR=<platforms/android-NN/android.jar>: FirstRunActivity and what it uses compile against that SDK;
#   - with PREVIEW_OUT=<dir>: firstrun-r3-*.png there, at the top screen's size (FONT_REGULAR, FONT_MEDIUM name the
#     fonts; default Roboto from Debian's fonts-roboto-unhinted if installed);
#   - with PREVIEW_FILM=<dir>: the pages walked through at 60 fps as numbered PNGs;
#   - with PREVIEW_FILM_STATES=<dir>: the states the walk leaves out (Wi-Fi joining and failing, Skip and Back tapped,
#     every card state with the erase asked, taken back and confirmed, the guide) at 60 fps; PREVIEW_FILM_PALETTE=blue.
# The pictures are host renders with made-up networks and a made-up card, not device screenshots.
#   sh android/launcher/tests/firstrun-test.sh
set -eu
here=$(cd "$(dirname "$0")" && pwd)
src=$here/../src/main/java/org/hypnos/launcher
out=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-firstrun-test.XXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 130' INT TERM
mkdir -p "$out/model" "$out/view"
# (FirstRun's words, Host.word: R.java made from src/main/res as aapt2 would and the stand-in Resources reading the same XML)
res=$here/preview/shim/android/content/res
javac --release 17 -nowarn -d "$out/model" "$res/HostXml.java" "$res/Resources.java" "$res/Configuration.java" "$here/preview/shim/android/os/LocaleList.java"
java -cp "$out/model" android.content.res.HostXml "$here/../src/main/res" "$out/gen" "$out/model"
javac --release 17 -Xlint:all -Werror -cp "$out/model" -d "$out/model" "$out/gen/org/hypnos/launcher/R.java" "$src/FirstRun.java" "$src/FirstRunWatch.java" "$here/java/FirstRunTest.java"
java -cp "$out/model" org.hypnos.launcher.FirstRunTest
# (the stand-ins and FirstRunPreview only: nothing of tests/preview's own previews, so the two change apart)
javac --release 17 -nowarn -d "$out/view" "$here/preview/shim/android/content/res/HostXml.java"
java -cp "$out/view" android.content.res.HostXml "$here/../src/main/res" "$out/gen" "$out/view"
javac --release 17 -nowarn -d "$out/view" $(find "$here/preview/shim" "$here/firstrun" -name '*.java') "$out/gen/org/hypnos/launcher/R.java" \
	"$src/Lang.java" "$src/Input.java" "$src/FirstRun.java" "$src/FirstRunView.java" "$src/Draw.java" "$src/Tokens.java" "$src/Spring.java" "$src/Tile.java" \
	"$src/Shapes.java" "$src/Systems.java" "$src/Nodes.java" "$here/preview/org/hypnos/launcher/NodeCheck.java" "$here/preview/org/hypnos/launcher/HighTextCheck.java" "$here/preview/org/hypnos/launcher/MirrorCheck.java" \
	"$here/java/Budget.java"
java -Djava.awt.headless=true -cp "$out/view" org.hypnos.launcher.FirstRunPreview checks
# a keyboard, a mouse or a trackpad, another controller's triggers and touch: the same state each way, the foot
# naming the keys in use, nothing allocated per frame (FirstRunInput)
java -Djava.awt.headless=true -cp "$out/view" org.hypnos.launcher.FirstRunInput
java -Xint -Djava.awt.headless=true -cp "$out/view" org.hypnos.launcher.FirstRunInput alloc
java -Xint -Djava.awt.headless=true -cp "$out/view" org.hypnos.launcher.FirstRunInput control
java -Xint -Djava.awt.headless=true -cp "$out/view" org.hypnos.launcher.FirstRunPreview alloc
java -Xint -Djava.awt.headless=true -cp "$out/view" org.hypnos.launcher.FirstRunPreview control
java -Djava.awt.headless=true -cp "$out/view" org.hypnos.launcher.FirstRunPreview contrast
roboto=/usr/share/fonts/truetype/roboto/unhinted/RobotoTTF
[ -f "$roboto/Roboto-Regular.ttf" ] || roboto=
# every page at font scale 0.85, 1, 1.3 and 2.0 with long network and card names: no words over words, off the screen,
# cut mid-character or into the rows (PREVIEW_ROBUST=<dir>: each as a PNG there)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out/view" org.hypnos.launcher.FirstRunPreview robust ${PREVIEW_ROBUST:-}
# the pages as TalkBack sees them (FirstRunPreview a11y; PREVIEW_A11Y=<dir>: each page's tree and outlined render)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out/view" org.hypnos.launcher.FirstRunPreview a11y ${PREVIEW_A11Y:-}
# High contrast text (the system's setting): every word pure white or black with an outline, 7:1 from what is around it
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out/view" org.hypnos.launcher.FirstRunPreview hightext ${PREVIEW_HIGHTEXT:-}
# the pseudo-locales en-XA and ar-XB (their words checked), right to left mirrored item by item (PREVIEW_LOCALES=<dir>: PNGs)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out/view" org.hypnos.launcher.FirstRunPreview locales ${PREVIEW_LOCALES:-}
# the 12 languages: every page and card state at font scale 1 and 1.3, the words checked, none left in English or cut
# short, Arabic mirrored (PREVIEW_LANGUAGES=<dir>: a contact sheet per language; the host's fonts, tests only)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out/view" org.hypnos.launcher.FirstRunPreview languages ${PREVIEW_LANGUAGES:-}
# the lifecycle: each page saved and made again from the saved state alone (the process killed in the background), a
# new language told in place, a new density or font scale made again: the same page, row and frame
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out/view" org.hypnos.launcher.FirstRunPreview lifecycle
# the first run's frame budget and cold start (FirstRunPerf; docs/gaming-lineage/firstrun.md, Motion and cost): one core and a
# busy sibling (taskset), p99 within the top screen's 120 Hz / 4; the start to the first frame in fresh JVMs
# (PREVIEW_PERF=<dir>: the budgets' CSVs, a chart, the cold start's numbers)
budget=; command -v taskset >/dev/null 2>&1 && budget="taskset -c 0"
$budget java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out/view" org.hypnos.launcher.FirstRunPerf budget ${PREVIEW_PERF:-}
$budget java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out/view" org.hypnos.launcher.FirstRunPerf cold ${PREVIEW_PERF:-}
if [ -n "${ANDROID_JAR:-}" ]; then
	# (R.java: HostXml's, made above from src/main/res)
	mkdir -p "$out/app"
	javac --release 17 -nowarn -cp "$ANDROID_JAR" -d "$out/app" $(find "$here/../src/main/java" "$out/gen" -name '*.java')
	echo "FirstRunActivity and the app: compile against $ANDROID_JAR"
fi
roboto=/usr/share/fonts/truetype/roboto/unhinted/RobotoTTF
[ -f "$roboto/Roboto-Regular.ttf" ] || roboto=
fonts="-Dfont.regular=${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}} -Dfont.medium=${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}"
if [ -n "${PREVIEW_OUT:-}" ]; then
	java -Djava.awt.headless=true $fonts -cp "$out/view" org.hypnos.launcher.FirstRunPreview render "$PREVIEW_OUT"
fi
if [ -n "${PREVIEW_FILM:-}" ]; then
	java -Djava.awt.headless=true $fonts -cp "$out/view" org.hypnos.launcher.FirstRunPreview film "$PREVIEW_FILM"
fi
# (PREVIEW_INPUT=<dir>: the foot with a pad, a keyboard, mid-crossfade and a mouse: FirstRunInput)
if [ -n "${PREVIEW_INPUT:-}" ]; then
	java -Djava.awt.headless=true $fonts -cp "$out/view" org.hypnos.launcher.FirstRunInput evidence "$PREVIEW_INPUT"
fi
if [ -n "${PREVIEW_FILM_STATES:-}" ]; then
	java -Djava.awt.headless=true $fonts -Dfilm.palette="${PREVIEW_FILM_PALETTE:-}" -cp "$out/view" org.hypnos.launcher.FirstRunPreview film-states "$PREVIEW_FILM_STATES"
fi
