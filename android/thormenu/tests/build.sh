#!/bin/sh
# ThorMenu without the ROM's build: compile it with javac against the public SDK's android.jar (plus the stand-ins in
# tests/stubs for the few hidden framework classes, never packaged), run the host tests, then package a real APK with
# the SDK's build tools (aapt2, d8, zipalign, apksigner) to measure its size and check its manifest and resources.
# The APK is signed with a throwaway key: the ROM's Soong build signs it with the platform key (Android.bp).
#
#   ANDROID_JAR=.../platforms/android-37/android.jar BUILD_TOOLS=.../build-tools/37.0.0 sh tests/build.sh
#
# Both come from dl.google.com/android/repository (platform-37.0_r02.zip, build-tools_r37_linux.zip). Without
# BUILD_TOOLS it stops after the host tests. Output: $OUT (default ./out-thormenu).
set -eu
here=$(cd "$(dirname "$0")/.." && pwd)
: "${ANDROID_JAR:?set ANDROID_JAR to an SDK platform android.jar (API 37)}"
OUT=${OUT:-$PWD/out-thormenu}
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/stubs" "$OUT/test" "$OUT/gen"

# the words (res/values/strings.xml) get their R ids as aapt2 gives them on the ROM (tests/strings GenR: the host
# builds compile without aapt2); the host's Str.Source (tests/strings HostStr) reads the same XML, in English and in
# the pseudo-locales en-XA and ar-XB it makes as aapt2's pseudolocalizer does
java "$here/tests/strings/GenR.java" "$here/res" "$OUT/gen"
R_JAVA="$OUT/gen/org/hypnos/thormenu/R.java"
export THORMENU_RES="$here/res"

echo "== javac (app + stand-ins) against $(basename "$(dirname "$ANDROID_JAR")")/android.jar"
find "$here/tests/stubs" -name '*.java' > "$OUT/stubs.list"
javac -nowarn --release 17 -d "$OUT/stubs" -cp "$ANDROID_JAR" @"$OUT/stubs.list"
find "$here/src" -name '*.java' > "$OUT/src.list"
echo "$R_JAVA" >> "$OUT/src.list"
javac -Xlint:all,-deprecation,-options -Werror --release 17 -d "$OUT/classes" -cp "$OUT/stubs:$ANDROID_JAR" @"$OUT/src.list"

echo "== host tests"
javac --release 17 -d "$OUT/test" -cp "$OUT/classes:$OUT/stubs:$ANDROID_JAR" "$here/tests/host/org/hypnos/thormenu/HostTests.java" \
    "$here/tests/strings/HostStr.java" "$here/tests/host/org/hypnos/thormenu/Words.java" \
    "$here/tests/host/org/hypnos/thormenu/ChordsTest.java" "$here/tests/host/org/hypnos/thormenu/FakeHub.java" \
    "$here/tests/host/org/hypnos/thormenu/HubTests.java" "$here/tests/host/org/hypnos/thormenu/Lifecycle.java" \
    "$here/tests/host/org/hypnos/thormenu/FailSoft.java"
java -cp "$OUT/test:$OUT/classes:$OUT/stubs:$ANDROID_JAR" org.hypnos.thormenu.HostTests
# fail soft (tests/host FailSoft.java, thormenu.md "Fail soft"): the crash record and safe mode, a bad preference
# file, the key handler never throwing in system_server, every hidden API call guarded, the notices in each
# language, a recording that can't start, HypnOS settings' read throwing
java -Dsrc.dir="$here/src/org/hypnos/thormenu" -Dstubs.dir="$here/tests/stubs" -cp "$OUT/test:$OUT/classes:$OUT/stubs:$ANDROID_JAR" org.hypnos.thormenu.FailSoft
# the pad's window chords (Chords.java, docs/gaming-lineage/gestures.md)
java -cp "$OUT/test:$OUT/classes:$OUT/stubs:$ANDROID_JAR" org.hypnos.thormenu.ChordsTest
# HypnOS settings (HubModel, Remap, docs/gaming-lineage/settings.md): the lines sent to hypnos-hwd, the remap flow,
# the hub's navigation, the pages' rows, the colors' contrast
java -cp "$OUT/test:$OUT/classes:$OUT/stubs:$ANDROID_JAR" org.hypnos.thormenu.HubTests
# the words (tests/host Words.java): no shown or spoken word left in the Java, a translator comment on every string,
# numbered placeholders, plurals, numbers in the locale's form, the pseudo-locales
java -cp "$OUT/test:$OUT/classes:$OUT/stubs:$ANDROID_JAR" org.hypnos.thormenu.Words
# the lifecycle (tests/host Lifecycle.java): every register undone, Subs, displays going and coming back, the hub's
# state across a process death (the view's part, a state saved and a configuration change in place: tests/preview)
java -Dsrc.dir="$here/src/org/hypnos/thormenu" -cp "$OUT/test:$OUT/classes:$OUT/stubs:$ANDROID_JAR" org.hypnos.thormenu.Lifecycle

echo "== MenuView on the host (tests/preview: Java2D stand-ins for the Android classes it draws with)"
# onDraw must allocate nothing while it moves (the entrance, focus, presses, tabs, a switch's morph, a slider, the
# loading indicators, the exit): counted per frame with -Xint (no JIT escape analysis), and a control run with an
# allocating text measure proves the count isn't blind. "motion" checks the motion's rules on the real onDraw (the
# entrance settles, the exit lets go in about 215 ms, frames stop at rest, the animator duration scale is obeyed).
# With PREVIEW_OUT (and FONT_REGULAR, FONT_MEDIUM: Roboto files) it also renders the preview PNGs there (the
# thormenu-motion-* ones mid-motion); with PREVIEW_FILM, a film of the menu at 60 fps as numbered PNGs.
mkdir -p "$OUT/preview"
javac -nowarn --release 17 -d "$OUT/preview" $(find "$here/tests/preview" -name '*.java') \
    "$here/tests/host/org/hypnos/thormenu/FakeHub.java" \
    "$here/src/org/hypnos/thormenu/MenuView.java" "$here/src/org/hypnos/thormenu/MenuNodes.java" "$here/src/org/hypnos/thormenu/Row.java" \
    "$here/src/org/hypnos/thormenu/Options.java" "$here/src/org/hypnos/thormenu/Theme17.java" \
    "$here/src/org/hypnos/thormenu/Shapes.java" "$here/src/org/hypnos/thormenu/Confirm.java" \
    "$here/src/org/hypnos/thormenu/PadArt.java" "$here/src/org/hypnos/thormenu/Guide.java" \
    "$here/src/org/hypnos/thormenu/Remap.java" "$here/src/org/hypnos/thormenu/HubModel.java" "$here/src/org/hypnos/thormenu/Crash.java" \
    "$here/src/org/hypnos/thormenu/Fit.java" "$here/src/org/hypnos/thormenu/Str.java" \
    "$here/src/org/hypnos/thormenu/MenuRows.java" "$here/src/org/hypnos/thormenu/HudModel.java" \
    "$here/src/org/hypnos/thormenu/GameProfile.java" "$here/src/org/hypnos/thormenu/BatteryLeft.java" \
    "$here/src/org/hypnos/thormenu/Inputs.java" "$here/src/org/hypnos/thormenu/ExtraDim.java" \
    "$here/tests/strings/HostStr.java" "$here/tests/strings/Fonts.java" "$R_JAVA" 2>&1 | grep -v '^Note:' || true
[ -f "$OUT/preview/org/hypnos/thormenu/Preview.class" ] || { echo "tests/preview: did not compile" >&2; exit 1; }
java -Xint -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.Preview alloc
# (and right to left in ar-XB with "High contrast text" on: the mirror and the outlines allocate nothing either)
java -Xint -Djava.awt.headless=true -Dstr.mode=ar-XB -Dhct=true -cp "$OUT/preview" org.hypnos.thormenu.Preview alloc
java -Xint -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.Preview control
java -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.Preview motion
# HypnOS settings on the same view (HubPreview: the real HubModel, a made-up device): the hub, a page opening, the
# pad's drawing and its lights, the remap flow, Help's pages, the exit; 0 bytes per frame there too. With HUB_OUT it
# renders the hub's pages as hub-r3-*.png; with HUB_FILM, a walk through it at 60 fps as numbered PNGs.
java -Xint -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.HubPreview alloc
java -Xint -Djava.awt.headless=true -Dstr.mode=ar-XB -Dhct=true -cp "$OUT/preview" org.hypnos.thormenu.HubPreview alloc
java -Xint -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.HubPreview control
# The accessibility tree (MenuNodes, tests/preview Nodes.java): every screen's nodes (one per item on screen, labelled,
# with its role, state and actions, where it is drawn), the actions doing what the pad does, the pad's focus and the
# accessibility focus moving together, the events (throttled; none with no service on), 48 dp touch targets; and
# onDraw allocating nothing with a screen reader on. With NODES_OUT, each screen's tree as text and a picture.
java -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.Nodes checks
java -Xint -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.Nodes alloc
# Text at any font scale (tests/preview Robust.java): the menu's and the hub's screens at 0.85, 1, 1.3 and 2.0, with
# everyday names and with long ones (German words with no space to break at): every text inside the view and inside
# the card, pill or chip it is drawn on, none over another, none cut inside a letter. With ROBUST_OUT, contact sheets.
# Surviving the lifecycle (tests/preview Survive.java): a state saved and a fresh view made from it drawn the same;
# each configuration change in place (font scale, language, direction, density, high contrast, palette) drawn as a
# fresh view made in the new configuration; nothing kept from before
java -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.Survive
java -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.Robust checks
# Right to left and high contrast text (tests/preview Locales.java): every screen mirrored item by item within 1 px
# (the pad's drawing kept as drawn), nothing drawn backwards; every text 7:1 against what is behind it with "High
# contrast text" on, both palettes. With LOCALES_OUT, contact sheets: en-XA and ar-XB at 1 and 1.3, high contrast.
java -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.Locales checks
# Every kind of input (tests/preview InputChecks.java, docs/gaming-lineage/thormenu.md "Input"): real key and motion
# events from the pad, a keyboard, a mouse, a touchpad, a finger and another controller; the same action by each lands
# in the same state; the hints follow the last input, crossfading, nothing moving; 0 bytes a frame meanwhile
java -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.InputChecks
java -Xint -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.InputChecks alloc
java -Xint -Djava.awt.headless=true -cp "$OUT/preview" org.hypnos.thormenu.InputChecks control
if [ -n "${LOCALES_OUT:-}" ]; then
    java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-}" -Dfont.medium="${FONT_MEDIUM:-}" \
        -cp "$OUT/preview" org.hypnos.thormenu.Locales render "$LOCALES_OUT"
fi
if [ -n "${ROBUST_OUT:-}" ]; then
    java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-}" -Dfont.medium="${FONT_MEDIUM:-}" \
        -cp "$OUT/preview" org.hypnos.thormenu.Robust render "$ROBUST_OUT"
fi
if [ -n "${NODES_OUT:-}" ]; then
    java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-}" -Dfont.medium="${FONT_MEDIUM:-}" \
        -cp "$OUT/preview" org.hypnos.thormenu.Nodes dump "$NODES_OUT"
fi
if [ -n "${HUB_OUT:-}" ]; then
    java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-}" -Dfont.medium="${FONT_MEDIUM:-}" \
        -cp "$OUT/preview" org.hypnos.thormenu.HubPreview render "$HUB_OUT"
fi
if [ -n "${HUB_FILM:-}" ]; then
    java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-}" -Dfont.medium="${FONT_MEDIUM:-}" \
        -cp "$OUT/preview" org.hypnos.thormenu.HubPreview film "$HUB_FILM"
fi
if [ -n "${PREVIEW_OUT:-}" ]; then
    java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-}" -Dfont.medium="${FONT_MEDIUM:-}" \
        -cp "$OUT/preview" org.hypnos.thormenu.Preview render "$PREVIEW_OUT"
fi
if [ -n "${PREVIEW_FILM:-}" ]; then
    java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-}" -Dfont.medium="${FONT_MEDIUM:-}" \
        -cp "$OUT/preview" org.hypnos.thormenu.Preview film "$PREVIEW_FILM"
fi
# The audit's scripted films (tests/preview Films.java): PREVIEW_FILMS=<dir> writes each as numbered PNGs and an
# events.csv; PREVIEW_FILM_SCRIPT picks them (comma-separated, default all), PREVIEW_FILM_PALETTE=blue the made-up
# blue system palette, PREVIEW_MEDIA a folder of game screenshots for the game behind the menu.
if [ -n "${PREVIEW_FILMS:-}" ]; then
    java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-}" -Dfont.medium="${FONT_MEDIUM:-}" \
        -cp "$OUT/preview" org.hypnos.thormenu.Films "${PREVIEW_FILM_SCRIPT:-all}" "$PREVIEW_FILMS" "${PREVIEW_FILM_PALETTE:-violet}"
fi

# The frame budget under a CPU throttle (tests/perf.sh: one core shared with a busy sibling): each scenario's p99
# within 8.33 ms / 4, a dragged slider on the finger, the first press after a start fast (the warm-up); a short run
# here (PERF=0 skips it; tests/perf.sh alone for the full one, OLD= for before/after)
if [ "${PERF:-1}" = 1 ]; then
    echo "== the frame budget (tests/perf.sh, short)"
    PERF_REPS=${PERF_REPS:-6} PERF_COLD=${PERF_COLD:-3} sh "$here/tests/perf.sh"
fi

[ -n "${BUILD_TOOLS:-}" ] || { echo "(no BUILD_TOOLS: not packaged)"; exit 0; }

echo "== aapt2 + d8 + zipalign + apksigner"
"$BUILD_TOOLS/aapt2" compile --dir "$here/res" -o "$OUT/res.zip"
"$BUILD_TOOLS/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" --manifest "$here/AndroidManifest.xml" \
    --min-sdk-version 36 --target-sdk-version 37 "$OUT/res.zip"
# (only ThorMenu's own classes are dexed: the stand-ins are the framework's, on the device already)
find "$OUT/classes" -name '*.class' > "$OUT/classes.list"
"$BUILD_TOOLS/d8" --release --min-api 36 --lib "$ANDROID_JAR" --classpath "$OUT/stubs" --output "$OUT" @"$OUT/classes.list"
cp "$OUT/base.apk" "$OUT/unaligned.apk"
(cd "$OUT" && zip -q -j unaligned.apk classes.dex)
"$BUILD_TOOLS/zipalign" -f -p 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"
[ -f "$OUT/test.jks" ] || keytool -genkeypair -keystore "$OUT/test.jks" -storepass testtest -keypass testtest \
    -alias t -keyalg RSA -keysize 2048 -validity 1 -dname CN=ThorMenuTest >/dev/null 2>&1
"$BUILD_TOOLS/apksigner" sign --ks "$OUT/test.jks" --ks-pass pass:testtest --out "$OUT/ThorMenu.apk" "$OUT/aligned.apk"
"$BUILD_TOOLS/apksigner" verify "$OUT/ThorMenu.apk"
"$BUILD_TOOLS/aapt2" dump badging "$OUT/ThorMenu.apk" | head -3
echo "ThorMenu.apk: $(wc -c < "$OUT/ThorMenu.apk") bytes (classes.dex $(wc -c < "$OUT/classes.dex"))"

echo "== the two resource overlays (built as RROs: their manifests and values must link)"
for o in lineage framework; do
    "$BUILD_TOOLS/aapt2" compile --dir "$here/overlay/$o/res" -o "$OUT/ov-$o.zip"
    "$BUILD_TOOLS/aapt2" link -o "$OUT/ov-$o.apk" -I "$ANDROID_JAR" --manifest "$here/overlay/$o/AndroidManifest.xml" \
        --min-sdk-version 36 "$OUT/ov-$o.zip"
    "$BUILD_TOOLS/aapt2" dump resources "$OUT/ov-$o.apk" | grep -E 'config_|^\s+\(\)' | head -4
done
