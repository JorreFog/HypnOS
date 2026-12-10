#!/bin/sh
# HypnosLauncher's tests on a PC (a JDK 17+, no Android): the launch table and the library (ModelTest), then the
# switcher's and the drawer's rules (java/run.sh). With ANDROID_JAR=<platforms/android-NN/android.jar> the whole app
# is also compiled against that SDK.  sh android/launcher/tests/run.sh
set -e
here=$(cd "$(dirname "$0")" && pwd)
src=$here/../src/main/java/org/hypnos/launcher
# (a folder of its own for each run, removed at the end: two runs at once never build into each other's)
out=$(mktemp -d "${TMPDIR:-/tmp}/hypnos-launcher-tests.XXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 130' INT TERM
javac --release 17 -Xlint:all -Werror -d "$out" "$src/LaunchTable.java" "$src/Library.java" "$here/java/ModelTest.java"
java -cp "$out" org.hypnos.launcher.ModelTest "$here" "$here/../../.."
# the start failing soft (FailSoftTest: preferences of the wrong type, no storage, a damaged card, a full disk, and the
# safe-mode gates in the source; docs/gaming-lineage/launcher.md, Fail soft). SharedPreferences: java/stub's part of it
javac --release 17 -Xlint:all -Werror -d "$out/failsoft" "$here/java/stub/android/content/SharedPreferences.java" "$src/Prefs.java" \
	"$src/LaunchTable.java" "$src/Library.java" "$here/java/FailSoftTest.java"
java -cp "$out/failsoft" org.hypnos.launcher.FailSoftTest "$src" "$here/../../../buildroot/board/thor/systems.conf"
# the backup's shared format (BackupTest: docs/gaming-lineage/backup.md): JSON, the version, preferences' types, merge
# and replace, the file written whole
javac --release 17 -Xlint:all -Werror -d "$out/backup" "$src/Json.java" "$src/BackupFormat.java" "$here/java/BackupTest.java"
java -cp "$out/backup" org.hypnos.launcher.BackupTest "$src"
# the shelves (ShelfTest): each shelf's sort and filter, the player's collections, a backup's play times put back
# (Systems reads its accents from Tokens: the preview's Android stand-ins under it)
javac --release 17 -nowarn -d "$out/shelf" $(find "$here/preview/shim" -name '*.java') "$src/Tokens.java" "$src/Json.java" "$src/BackupFormat.java" "$src/Systems.java" "$src/LaunchTable.java" \
	"$src/Library.java" "$src/Shelf.java" "$src/Shelves.java" "$here/java/ShelfTest.java"
java -cp "$out/shelf" org.hypnos.launcher.ShelfTest
sh "$here/java/run.sh"
# the bottom screen's system calls when the system says no: hidden calls absent, refused, broken; public ones refused
sh "$here/hidden/run.sh"
# the notifications' listener and the player through their lifecycle: a list read while the system unbinds, safe mode's
# Do Not Disturb given back and the listener bound again after it, the player's sessions let go at stop (ShadeLifeTest)
sh "$here/shade/run.sh"
# the words (docs/gaming-lineage/launcher.md, Languages): R.java made from src/main/res as aapt2 would (HostXml: a
# string or plural it can't read, or an apostrophe aapt2 refuses, fails here), and no word a person sees or hears
# written into the Java (Literals; tests/strings-allowed.txt: what isn't translated). Each screen's files are listed.
mkdir -p "$out/res"
javac --release 17 -Xlint:all -Werror -d "$out/res" "$here/preview/shim/android/content/res/HostXml.java" "$here/java/Literals.java"
java -cp "$out/res" android.content.res.HostXml "$here/../src/main/res" "$out/gen" "$out/res"
java -cp "$out/res" org.hypnos.launcher.Literals "$here/strings-allowed.txt" "$src/Lang.java"
# the translations (Translations: in the 12 languages every string and plural there, the same placeholders, the CLDR
# plural categories, nothing left in English unless tests/translations-allowed.txt allows it). The top screen's files:
javac --release 17 -Xlint:all -Werror -d "$out/res" -cp "$out/res" "$here/java/Translations.java"
java -cp "$out/res" org.hypnos.launcher.Translations "$here/../src/main/res" "$here/translations-allowed.txt" - strings.xml strings_top.xml
# the top screen's lifecycle on a PC (LifecycleTest): the other screen as the display list changes, and every receiver,
# listener, callback and posted runnable of Home and its helpers given back (TopLife, in preview.sh: the state itself)
javac --release 17 -Xlint:all -Werror -d "$out/life" "$src/Screens.java" "$here/java/LifecycleTest.java"
java -cp "$out/life" org.hypnos.launcher.LifecycleTest "$src/HomeActivity.java" "$src/Status.java" "$src/Core.java" "$src/TopView.java" \
	"$src/GamePage.java" "$src/Games.java" "$src/Covers.java" "$src/Art.java"
# (and the bottom screen's: the notifications' listener, the player's sessions, the sheet's posted reads)
java -cp "$out/life" org.hypnos.launcher.LifecycleTest "$src/BottomActivity.java" "$src/ShadeLink.java" "$src/Notices.java" "$src/Media.java"
# (the bottom screen's and the first run's files, their own allowlist: tests/translations-allowed-bottom.txt)
java -cp "$out/res" org.hypnos.launcher.Translations "$here/../src/main/res" "$here/translations-allowed-bottom.txt" - strings_bottom.xml strings_firstrun.xml
# (the top screen: TopView, Home, the game page, what they draw and say with, the starts' errors)
java -cp "$out/res" org.hypnos.launcher.Literals "$here/strings-allowed.txt" "$src/TopView.java" "$src/HomeActivity.java" \
	"$src/GamePage.java" "$src/Covers.java" "$src/Art.java" "$src/Draw.java" "$src/Tile.java" "$src/Status.java" \
	"$src/Library.java" "$src/Games.java" "$src/Core.java" "$src/Entrance.java" "$src/Played.java" "$src/Care.java" "$src/Keys.java" \
	"$src/Safe.java" "$src/App.java" "$src/Json.java" "$src/BackupFormat.java" "$src/BackupPrefs.java" "$src/Backup.java" \
	"$src/HomeMenus.java" "$src/Shelf.java" "$src/Shelves.java"
# (the bottom screen, the window gestures and their tray, and their activity's helpers: strings_bottom.xml)
java -cp "$out/res" org.hypnos.launcher.Literals "$here/strings-allowed.txt" "$src/BottomView.java" "$src/BottomActivity.java" "$src/Apps.java" \
	"$src/Tray.java" "$src/Switcher.java" "$src/TaskWatch.java" "$src/Decode.java" "$src/GestureView.java" "$src/Gestures.java" "$src/EdgeGesture.java" "$src/Screens.java" \
	"$src/AutoLaunch.java" "$src/AutoRules.java" "$src/Shade.java" "$src/ShadeView.java" \
	"$src/ShadeLink.java" "$src/Notices.java" "$src/Media.java" "$src/Quick.java"
# (the first run: strings_firstrun.xml)
java -cp "$out/res" org.hypnos.launcher.Literals "$here/strings-allowed.txt" "$src/FirstRun.java" "$src/FirstRunView.java" "$src/FirstRunActivity.java" "$src/FirstRunWatch.java"
if [ -n "$ANDROID_JAR" ]; then
	mkdir -p "$out/app"
	# (R.java: HostXml's, made above from src/main/res)
	javac --release 17 -nowarn -cp "$ANDROID_JAR" -d "$out/app" $(find "$here/../src/main/java" "$out/gen" -name '*.java')
	echo "the whole app: compiles against $ANDROID_JAR"
fi
