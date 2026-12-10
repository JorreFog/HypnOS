#!/bin/sh
# HypnosLauncher's two views on a PC (a JDK 17+, no Android, no device): TopView and BottomView are compiled, as they
# are, against the Java2D stand-ins in tests/preview/shim (never packaged) and driven by tests/preview's Preview:
#   - the views driven with the pad (checks): the top screen's tab strip and its order, L1 and R1 and their wrap,
#     left and right and their ends, the focused tile's size against its neighbours', the hint bar's words in each
#     place, the game page (its pills, values, Hide, B back, the cover's flight), favourites and options, the
#     error chip and Set up, the empty panel's Rescan, Recently added; the bottom screen's tabs, large card and
#     close actions, L2 and R2 in the Apps grid, the search finding games first,
#   - the allocation check: onDraw must allocate 0 bytes while its springs move, and ask for no frame once settled
#     (counted per frame under -Xint; a control run proves the count isn't blind),
#   - the contrast check: every text and surface pair the views draw is 4.5:1 or more, in two palettes,
#   - the focus check: a reload (new tiles, the games played last reordered, a row added) keeps the top screen's
#     focus on the game or app it was on,
#   - with PREVIEW_OUT=<dir>: preview PNGs there (launcher-design-*.png; PREVIEW_PREFIX names them otherwise), at the panels' sizes and density 2.
#     FONT_REGULAR and FONT_MEDIUM name the font files (default: Roboto from Debian's fonts-roboto-unhinted, if it
#     is installed; the fonts are for these renders only and are not in the APK).
# The pictures are previews with made-up games and generated art, not device screenshots.
#   - with PREVIEW_MEDIA=<dir> as well: a second set (launcher-design-*-media.png) whose games come from that folder,
#     to see the launcher with a real collection's box art: <dir>/<System name>/<Game title>.png is a game's cover,
#     <Game title>.snap.png beside it a screenshot (used as a running task's picture). The folder is yours: keep it
#     outside the repository. No cover, list of titles or render made from one is committed, and none is in the APK.
#   - with PREVIEW_FILM=<dir>: the motion as a film, numbered PNGs at 60 fps (frame-NNNN.png) of both screens as the
#     Thor is held (the top screen above the bottom one at their real sizes, a thin dark hinge between), and
#     screens.txt (sizes, positions, fps, frame count, the entrance's first frame). A scripted ~22 s: the entrance from
#     black as after a boot, a rest, moves right and left along the row, R1 and L1 through the tabs, a game's
#     details, R2 and L2 paging a system's row, the bottom screen's grid, a search narrowing it and cleared, its
#     tabs, a Running card closed and back, then a game chosen (its press and the loading indicator). PREVIEW_MEDIA's games if it is set. No video is
#     made; keep the frames outside the repository (renders of your media folder never belong in it).
#     PREVIEW_FILM_SCRIPT=page films the game page instead (~22 s): Recently added, a game's page (its cover flying
#     out of the row, its pills, Performance and Emulator changed, B back), a failed start's error chip, the bottom
#     screen's search finding games first, R2 and L2 paging the Apps grid.
#     PREVIEW_FILM_SCRIPT=bottom films the bottom screen (~30 s): its grid, the search typed letter by letter (games
#     first, nothing found, cleared), touch drags and taps, the Running tab's cards closed one by one and all, Select's hop.
#     PREVIEW_FILM_PALETTE=blue: the film in the made-up blue system palette.
#
#   The allocation check also runs the entrance, tab changes, the sheets, a press (the squeeze) and, on the top
#   screen, the loading indicator.
#
#   sh android/launcher/tests/preview.sh
#   PREVIEW_OUT=/tmp/shots sh android/launcher/tests/preview.sh
set -eu
here=$(cd "$(dirname "$0")" && pwd)
src=$here/../src/main/java/org/hypnos/launcher
# (a folder of its own for each run, removed at the end: parallel runs never collide)
out=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-launcher-preview.XXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 130' INT TERM
# (the words: R.java made from src/main/res as aapt2 would, and the stand-in Resources reading the same XML: HostXml)
javac --release 17 -nowarn -d "$out" "$here/preview/shim/android/content/res/HostXml.java"
java -cp "$out" android.content.res.HostXml "$here/../src/main/res" "$out/gen" "$out"
javac --release 17 -nowarn -d "$out" $(find "$here/preview" -name '*.java') "$out/gen/org/hypnos/launcher/R.java" \
	"$src/TopView.java" "$src/BottomView.java" "$src/Draw.java" "$src/Tokens.java" "$src/Spring.java" "$src/Tile.java" \
	"$src/Shapes.java" "$src/Entrance.java" "$src/Systems.java" "$src/GestureView.java" "$src/EdgeGesture.java" "$src/Tray.java" \
	"$src/Nodes.java" "$src/Covers.java" "$src/Decode.java" "$src/Lang.java" "$src/Input.java" "$src/Care.java" \
	"$src/Played.java" "$src/Shade.java" "$src/ShadeView.java" "$here/java/Budget.java"
# the frame budget's squeeze (tests/java/Budget.java): a timing run as `$budget java ...` is pinned to one core, where
# Budget.squeeze() starts a busy sibling; without taskset the timings run free and say so
budget=; command -v taskset >/dev/null 2>&1 && budget="taskset -c 0"
# the words' host support on its own: the real XML, the locale switch, en-XA and ar-XB, plurals (StringsTest)
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.StringsTest
# the accessibility helper (Nodes) on its own, with a made-up view
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.NodesTest
# the top screen's node tree in each of its states (TopA11y: docs/gaming-lineage/launcher.md, Accessibility)
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.TopA11y checks
# (and onDraw with TalkBack's ring: 0 bytes a frame, counted under -Xint as Preview alloc is, with a control)
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.TopA11y alloc
# the top screen at font scales 0.85 to 2, with very long names, no games (TopStress)
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.TopStress checks
# what it costs: covers decoded at their size and bounded in bytes, idle with no frames, no text measured again (TopLean)
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.TopLean
# the top screen against its frame budget (TopBudget: every film's onDraw and keys at 120 Hz within 2.08 ms at p99 on
# one core shared with a busy sibling; input to settle; screen care's step; cold start's share of the view; 1000 to
# 10000 games; onTrimMemory at every level) and its covers on a cold cache (TopCovers: the decode, a cover's arrival
# on the main thread, Art's worker after a start in a long row and a held key). PREVIEW_BUDGET=<dir>: CSVs and charts
$budget java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.TopBudget ${PREVIEW_BUDGET:+evidence "$PREVIEW_BUDGET"}
$budget java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.TopCovers ${PREVIEW_BUDGET:+evidence "$PREVIEW_BUDGET"}
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.Preview checks
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.Preview alloc
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.Preview control
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.Preview contrast
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.Preview focus
# the window gestures' feedback (GestureView: docs/gaming-lineage/gestures.md): the same three checks, and its motion
# frame by frame (checks: a cancelled carry keeps its scrim until the card covers the screen, the tray's height springs)
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.GesturePreview alloc
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.GesturePreview control
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.GesturePreview checks
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.GesturePreview contrast
roboto=/usr/share/fonts/truetype/roboto/unhinted/RobotoTTF
[ -f "$roboto/Roboto-Regular.ttf" ] || roboto=
# the bottom screen's quick settings and notifications sheet (round 10, ShadeView): pad, keyboard, mouse, touch and
# TalkBack along both pages, the plate inside the sheet, the words in every language at font scales to 2 (in Roboto, as TopLang's); 0 bytes a
# frame (-Xint, and a control); its colours at 4.5:1 in both palettes and high contrast
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.ShadePreview checks
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.ShadePreview alloc
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.ShadePreview control
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.ShadePreview contrast
# the status row's buttons (round 10: the player, the bell and its count, the quick settings): up from the tabs, a
# tap, a mouse, TalkBack, L3 and R3, right to left, safe mode, the words; 0 bytes a frame (-Xint, and a control)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.StatusPreview checks
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.StatusPreview alloc
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.StatusPreview control
# the top screen's languages (TopLang): en-XA and ar-XB at font scales 1 and 1.3 in both palettes (nothing over, off
# or cut, no English left), right to left equal to left to right reflected within 1 px (nodes too), the pad's sides
# in right to left, high contrast text pure black or white with an outline at 7:1 or more
# (PREVIEW_LANG=<dir>: lang-en-XA.png, lang-ar-XB.png, lang-hc.png and the game page in each)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.TopLang checks
# the top screen surviving the lifecycle (TopLife): a process death in each state (saved, a fresh view made from the
# Bundle, the same state and frame), the language, direction, contrast, font size, display size and palette changed
# while running (the state kept, no stale word, nothing left posted), the other screen gone and back
# (PREVIEW_LIFE=<dir>: life-<state>.png, before and after a process death)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.TopLife ${PREVIEW_LIFE:+render "$PREVIEW_LIFE"}
# the top screen with every kind of input (TopInput: docs/gaming-lineage/launcher.md, Input): the same action by the
# pad, a keyboard, a mouse and touch lands in the same state; another pad's buttons and analog triggers; hover and the
# hand; the foot's keys or nothing, crossfaded; screen care's shift and dim; 0 bytes per frame (-Xint, and a control)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.TopInput checks
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.TopInput alloc
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.TopInput control
# the top screen failing soft (TopSafe: docs/gaming-lineage/launcher.md, Fail soft): safe mode's notice, the storage
# full, no all-files access, the games' read failed, safe mode with no bottom screen; in English, the 12 languages,
# en-XA and ar-XB, font scales 1 to 2, both palettes: nothing over, off or cut, the notice clear of the hero and above
# the row, TalkBack reading each, high contrast; the notice fading in and out at 0 bytes a frame (-Xint, a control)
# (PREVIEW_SAFE=<dir>: safe-<state>-*.png and before-after-sheet.png)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.TopSafe checks
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.TopSafe alloc
if [ -n "${PREVIEW_SAFE:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.TopSafe render "$PREVIEW_SAFE"
fi
# round 10's top screen (TopShelves: docs/gaming-lineage/launcher.md, Sort and filter, Collections, Backup, Resume): L3's
# sort sheet, R3's last game from anywhere, the sheet's menus (radio buttons, check boxes, a switch; B up a level; a
# change of menu crossfading), the page's Collections pill, a collection's tab; in English, the 12 languages, en-XA and
# ar-XB, font scales 1 to 2, both palettes; 0 bytes a frame while the menus change (-Xint, a control)
# (PREVIEW_SHELVES=<dir>: shelves-<state>-*.png and before-after-sheet.png)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.TopShelves checks
java -Xint -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.TopShelves alloc
if [ -n "${PREVIEW_SHELVES:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.TopShelves render "$PREVIEW_SHELVES"
fi
if [ -n "${PREVIEW_LANG:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.TopLang render "$PREVIEW_LANG"
fi
# the bottom screen at the edges of what it is given (Robust): font scale 0.85 to 2.0, long names, no apps and 300,
# 2000 games, nothing found, nothing running, the clock and the battery: no words over words, off the screen or cut
# mid-character (with PREVIEW_ROBUST=<dir>: every state as a PNG there)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.Robust checks
# every hint the bottom screen's foot owes fits it (FootFit): the real fonts, font scales 1 to 2, English, the 12
# languages, en-XA and ar-XB, the pad's names and a keyboard's, each place the focus can be: in the foot's line (none
# dropped), drawn whole, two lines at most (PREVIEW_FOOT=<dir>: some places as PNGs)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.FootFit ${PREVIEW_FOOT:+render "$PREVIEW_FOOT"}
# the bottom screen, the tray and the first run as TalkBack sees them (BottomA11y; PREVIEW_A11Y=<dir>: each state's
# node tree as text and a render with the nodes outlined)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.BottomA11y
if [ -n "${PREVIEW_A11Y:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.BottomA11y evidence "$PREVIEW_A11Y"
fi
# the bottom screen with a keyboard, a mouse or a trackpad, another controller's triggers and touch: the same thing
# done each way lands in the same state; the hints follow the kind in use (BottomInput; PREVIEW_INPUT=<dir>: pictures)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.BottomInput
if [ -n "${PREVIEW_INPUT:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.BottomInput evidence "$PREVIEW_INPUT"
fi
# High contrast text (the system's setting) on the bottom screen and the tray: every word pure white or black with an
# outline, 7:1 from what is around it, both palettes, font scale 1 and 1.3 (HighText; PREVIEW_HIGHTEXT=<dir>: the PNGs)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.HighText ${PREVIEW_HIGHTEXT:+render "$PREVIEW_HIGHTEXT"}
# the pseudo-locales en-XA and ar-XB on the bottom screen and the tray: their words checked; right to left, each state
# the left-to-right one mirrored item by item, the pad's sides keeping their place (Locales; PREVIEW_LOCALES=<dir>: PNGs)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.Locales
if [ -n "${PREVIEW_LOCALES:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.Locales render "$PREVIEW_LOCALES"
fi
# the 12 languages on the bottom screen and its tray, font scale 1 and 1.3: their words checked, none left in English or
# cut short, Arabic mirrored, the shoulder keys' names where the keys are (Locales languages; PREVIEW_LANGUAGES=<dir>:
# a contact sheet per language; the host's fonts draw CJK, Arabic and Cyrillic, tests only)
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.Locales languages ${PREVIEW_LANGUAGES:-}
# the bottom screen and its tray through what Android does to an app (Lifecycle): the process killed and the screen made
# again from its saved Bundle alone (the same frame), a language, direction, night mode or High contrast text in place
# (a fresh view's frame), a new density, font scale or palette made again with the state kept
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.Lifecycle
# broken and huge picture files, real ones, through the covers' decode (Decode) and drawn by the bottom screen (Pictures)
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.Pictures
# the bottom screen lean (Lean): the drawer's icons held for its window only, the pictures at their drawn sizes, a
# resting icon's circle a few cubics; LeanTime: onDraw's median and p99 over a film (printed), nothing drawn idle
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.Lean
java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.LeanTime
# the bottom screen's performance (BottomPerf; docs/gaming-lineage/launcher.md, Performance): onTrimMemory at every
# level (what goes, the bytes, the next frame), the drawer's work from 100 to 1600 apps and 1250 to 20000 games (linear
# or better), the frame budget (one core and a busy sibling: $budget; p99 within 60 Hz / 4) for the grid with 400
# apps, the search with 5000 games, 12 Running cards and the tray, and the cold start to the first frame before and
# after (fresh JVMs). PREVIEW_PERF=<dir>: the budgets' CSVs, a chart of their distributions and the cold start's numbers
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.BottomPerf memory
java -Djava.awt.headless=true -cp "$out" org.hypnos.launcher.BottomPerf scale
$budget java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.BottomPerf budget ${PREVIEW_PERF:-}
$budget java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
	-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.BottomPerf cold ${PREVIEW_PERF:-}
if [ -n "${PREVIEW_ROBUST:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.Robust render "$PREVIEW_ROBUST"
fi
if [ -n "${PREVIEW_FILM:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" \
		-Dfilm.script="${PREVIEW_FILM_SCRIPT:-}" -Dfilm.palette="${PREVIEW_FILM_PALETTE:-}" -cp "$out" org.hypnos.launcher.Preview film "$PREVIEW_FILM" "${PREVIEW_MEDIA:-}"
fi
# PREVIEW_FILM_TOP=<dir>: the top screen alone (1920x1080, 60 fps, frame-NNNN.png, cues.csv, state.csv), driven by
# PREVIEW_FILM_TOP_SCRIPT (TopFilm: nav, letters, page, misc, empty, blue, strip); PREVIEW_MEDIA's covers if set;
# PREVIEW_FILM_TOP_LANG (en-XA, ar-XB, ...) and PREVIEW_FILM_TOP_HC=1 (high contrast text)
if [ -n "${PREVIEW_FILM_TOP:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" \
		-Dfilm.lang="${PREVIEW_FILM_TOP_LANG:-}" -Dfilm.hc="${PREVIEW_FILM_TOP_HC:-}" \
		-cp "$out" org.hypnos.launcher.TopFilm "$PREVIEW_FILM_TOP" "${PREVIEW_MEDIA:-}" "${PREVIEW_FILM_TOP_SCRIPT:-nav}"
fi
# PREVIEW_STRESS=<dir>: the top screen under stress, one PNG per case (font scales, long names, data, covers, status)
if [ -n "${PREVIEW_STRESS:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.TopStress render "$PREVIEW_STRESS"
fi
# PREVIEW_A11Y=<dir>: the top screen's node trees as text and renders with each node outlined (a11y-<state>.txt/.png)
if [ -n "${PREVIEW_A11Y:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -cp "$out" org.hypnos.launcher.TopA11y evidence "$PREVIEW_A11Y"
fi
# PREVIEW_FILM_GESTURES=<dir>: a throw from the bottom screen to the top one at 60 fps (frame-NNNN.png), both screens
if [ -n "${PREVIEW_FILM_GESTURES:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" \
		-cp "$out" org.hypnos.launcher.GesturePreview film "$PREVIEW_FILM_GESTURES" "${PREVIEW_MEDIA:-}"
fi
# PREVIEW_FILM_ALL=<dir>: every window gesture and pad move one after another at 60 fps (GesturePreview film-all)
if [ -n "${PREVIEW_FILM_ALL:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" -Dfilm.palette="${PREVIEW_FILM_PALETTE:-}" \
		-cp "$out" org.hypnos.launcher.GesturePreview film-all "$PREVIEW_FILM_ALL" "${PREVIEW_MEDIA:-}"
fi
# PREVIEW_FILM_PAD=<dir>: the pad's moves (Thor + Up, then Thor + Left) at 60 fps, both screens
if [ -n "${PREVIEW_FILM_PAD:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" \
		-cp "$out" org.hypnos.launcher.GesturePreview film-pad "$PREVIEW_FILM_PAD"
fi
if [ -n "${PREVIEW_OUT:-}" ]; then
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" \
		-Dpreview.prefix="${PREVIEW_PREFIX:-launcher-design-}" -cp "$out" org.hypnos.launcher.Preview render "$PREVIEW_OUT"
	# the window gestures (gestures-*.png: both screens composed), and again with PREVIEW_MEDIA's pictures
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" \
		-cp "$out" org.hypnos.launcher.GesturePreview render "$PREVIEW_OUT"
	# the quick settings and notifications sheet (shade-*.png) and the status row's buttons (launcher-design-status*.png)
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" \
		-cp "$out" org.hypnos.launcher.ShadePreview render "$PREVIEW_OUT"
	java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
		-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" \
		-cp "$out" org.hypnos.launcher.StatusPreview render "$PREVIEW_OUT"
	if [ -n "${PREVIEW_MEDIA:-}" ]; then
		java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
			-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" \
			-cp "$out" org.hypnos.launcher.GesturePreview render "$PREVIEW_OUT" "$PREVIEW_MEDIA"
	fi
	# and again with the games of a folder of your own, if PREVIEW_MEDIA names one (see the head of this file)
	if [ -n "${PREVIEW_MEDIA:-}" ]; then
		java -Djava.awt.headless=true -Dfont.regular="${FONT_REGULAR:-${roboto:+$roboto/Roboto-Regular.ttf}}" \
			-Dfont.medium="${FONT_MEDIUM:-${roboto:+$roboto/Roboto-Medium.ttf}}" \
			-Dpreview.prefix="${PREVIEW_PREFIX:-launcher-design-}" -cp "$out" org.hypnos.launcher.Preview render "$PREVIEW_OUT" "$PREVIEW_MEDIA"
	fi
fi
