# The first run

Roadmap R8 (`structure.md`). Five pages the launcher shows once, after Home is up: language, Wi-Fi, time zone, games
storage, "You're set". There is still no setup wizard in the image and the device is still provisioned from the first
boot (`home-boot.md`, "First run: no wizard"): these pages are an ordinary activity of the launcher, not a step of the
boot.

Code: `android/launcher/src/main/java/org/hypnos/launcher/FirstRun.java` (the pages as a state machine, plain Java),
`FirstRunView.java` (the drawing), `FirstRunActivity.java` (the real settings), and the helper that changes them,
`android/homeboot/firstrun` (`HypnosFirstRun`; its interface is in `home-boot.md`, "The first run's helper").

## When it runs

- **After Home.** `HomeActivity.onResume` calls `FirstRunActivity.offer(this)`, the only line in the launcher's shared
  files. 1.5 s later, once per start of the launcher's process, it starts `FirstRunActivity` in a task of its own
  (`org.hypnos.launcher.firstrun`, not in Recents). Home, the bottom screen and the Thor menu are all running under
  it. Nothing in the boot waits for it, and anything it throws is caught and logged: what is left is Home.
- **Once.** The launcher keeps `done` in its device-protected preferences (`firstrun`), set when the last page is
  left by any of its ways out (also when every page was skipped). It also tells the helper (`finish`).
- **Not for ever.** Each start counts as an offer (`offers`). Pressing Home during the pages closes them without
  finishing; they are offered again at the launcher's next start. After three offers without a finish
  (`FirstRun.MAX_OFFERS`) they are not offered again: pages that fail every time must not come back at every boot.
- **The build switch.** `HYPNOS_FIRSTRUN` (`android/product/gaming/home-boot.mk`), now `true` by default, adds
  `HypnosFirstRun`. `offer()` looks for the helper's provider: an image built with `HYPNOS_FIRSTRUN=false` has no
  first run at all.
- To see it again on a device: `adb shell am start -n org.hypnos.launcher/.FirstRunActivity` as root, or clear the
  launcher's `firstrun` preferences file and restart the launcher.

## The pages

One layout for all five, on the top screen (the pad's keys go there): at the left the HypnOS mark, the step, the
title and two or three lines on what the page is for, over a large shape that morphs into another with each page
(Material's loading shapes, held still); at the right the page's rows in a container; at the foot the pad's hints and
the Skip button.

| Page | Rows | What A does | Real API |
|---|---|---|---|
| Language | the languages the build ships, each under its own name, the current one ticked and focused | sets the system language and goes on | helper `locales`, `setLocale` (`LocalePicker.updateLocales`, `CHANGE_CONFIGURATION`) |
| Wi-Fi | a switch; the networks in reach, strongest first, with "Open" or "Password"; "Other network" | the switch turns Wi-Fi on or off; an open network is joined directly; a network with a password, and "Other network", open the system's Wi-Fi panel (`Settings.Panel.ACTION_WIFI`, else `ACTION_WIFI_SETTINGS`); the joined network goes on | helper `wifiState`, `setWifiEnabled`, `wifiScan`, `wifiConnect` (`WifiManager`, `NETWORK_SETTINGS`); polled every 1.5 s while the page is in front, a scan every third poll |
| Time zone | "Set the time from the network" (a switch); the places of the world west to east, as "Berlin · GMT+1", the current one ticked and focused | sets the zone and goes on | ICU's canonical location zones; helper `setTimeZone` (`AlarmManager.setTimeZone`), `setAutoTime` |
| Games storage | by what the card is: none; a card with a `roms` folder (ready); a card without one ("Use SD card for games"); a card that can't be read ("Erase and format"); checking or formatting | makes `roms/` on the card (the launcher then reads its games there: `Core.storageChanged`); erases a card only after a second A on the row, which then reads "Press A again to erase it"; "Keep games on the internal storage" always goes on | helper `card`, `formatCard` (`StorageManager.getDisks`, `partitionPublic`); polled every 1.5 s |
| You're set | "Open at startup" (only when there is an app to list; "Off" until one is chosen), "Show the button guide" (only if something answers its intent), "Start playing" | Open at startup opens a list in place (the title "Open at startup", the body says it opens after each restart and B held keeps Home; "Nothing: stay on Home", then the apps as the drawer lists them, the choice ticked and focused): A picks one, sets parity row `apps.auto_launch` (`AutoLaunch.set`, the same preference as the bottom screen's options) and returns to the row, which then names it; B takes the list back with nothing changed. The other rows end the first run; the guide's also opens the guide | below; launcher.md, "An item's options and Open at startup" |

A password is not typed in these pages: a Wi-Fi password needs a keyboard and the system's own panel has one, the
network list and the error states for it. That is the one place the pages hand over to a system screen. The pages
stay under the panel and go on polling when it closes.

Without an answer from the helper (it is there but a call fails) the pages still work: the card is read with the
public `StorageManager`, and language, Wi-Fi and time zone become one row each that opens Settings' own screen.

The words are English only, as the rest of the launcher: choosing a language changes the system and every app with
translations, not these pages.

### Rules (tested: `tests/java/FirstRunTest.java`, 145 checks)

- Every page has **Skip** (Y, Start, or the button at the foot): the next page, nothing changed. It reads "Next" once
  the page's own thing is done (connected; the games folder exists) and "Finish" on the last page.
- **B** goes back a page. On the first page it does nothing. On the last page it goes back; it does not end. With
  Open at startup's list (or the erase question) open, B only closes it, and the foot says "Cancel".
- **Open at startup is optional.** Off by default; the focus on the last page stays on "Start playing"; Skip,
  "Finish" and "Start playing" never choose anything, also with the list open (`FirstRunTest.autostart`).
- **A** does what the focused row says. A dimmed row does nothing, a row that is working (joining a network) does
  nothing more. A join that fails (the helper refuses it, or it is not joined within 20 s) stops working on its row,
  which reads "Couldn't connect" with an error mark; A on it tries again.
- Erasing a card asks on the row itself; B, moving off the row or leaving the page takes the question back. The focus
  starts on the safe row, never on Erase.
- The end is reached once, whatever the path, and nothing acts after it.
- Up and down move a row, L1 and R1 (L2, R2) a screenful. A held button acts once; only the d-pad repeats.
- Touch: a tap on a row, on Skip, on the "B Back" hint; a drag scrolls the rows and picks nothing.
- Every kind of input (round 6, `Input.java`): a keyboard's Tab and Shift+Tab move down and up the rows, Home and
  End to the first and the last, PgUp and PgDn a screenful, Enter and Space are A, Esc is B, Ctrl+D (the launcher's
  Y) and the menu key (the pad's Start) skip; Alt and Meta chords are the system's. A mouse or a trackpad: the row,
  Back or Skip under the pointer gets M3's hover layer (`onSurface` at 8 %, not the pad's focus) and a hand pointer,
  the wheel and two fingers scroll the rows on their spring (64 dp a notch), a click is a tap. Another controller's
  analog triggers are L2 and R2 past half way, never twice with their keys; its stick is Android's D-pad keys. The
  foot names the keys in use: the pad's glyphs (pad, touch), a keyboard's (Enter Select, Esc Back, Ctrl+D Skip), or
  none with a mouse (Back and Skip stay, as buttons); a change crossfades the foot with nothing above it moving.
  `FirstRunInput` (firstrun-test.sh, 42 checks): the next page reached by pad, keyboard (Enter, Space), mouse and
  touch in the same state, the keys, the foot, the pointer, the triggers, 0 bytes per frame while the foot crossfades.

### Motion and cost

Springs only (the launcher's `Tokens`): the focus pill follows the focus and squeezes on A, the rows scroll, a page's
words and rows slide in from the side they come from, the step's pill widens, the shape morphs, the whole thing fades
in from black. Frames are asked for only while one of them moves, or a row shows the loading indicator. `onDraw`
allocates nothing: text is cut and wrapped when the model changes. The activity's worker thread ends with it; after
the first run nothing of it stays in memory but the classes.

Round 7: the guide's activity is looked for on the worker with the lists (`load`), not in `onCreate`, so the first
frame waits on no package-manager call (`AutoTest`). `FirstRunPerf` (firstrun-test.sh) measures the language page
(26 languages) and the time zone page (every zone) with the launcher's shared frame budget (`tests/java/Budget.java`,
one core and a busy sibling, p99 within 120 Hz / 4 = 2.08 ms): on the host, frames 0.023 and 0.063 ms, keys 0.103
and 0.033 ms at p99; and the cold start in fresh JVMs: the first frame at 622 ms median on the host, the lists 522 ms
later on the worker. `PREVIEW_PERF=<dir>` writes the CSVs, `firstrun-budget.png` and `firstrun-cold.txt`.

## The guide

The last page links to the button guide (R5): the Thor menu's HypnOS settings answers it with its Help page
(`HubActivity`, an intent filter for the action below). The contract:

- The launcher sends `startActivity(new Intent("org.hypnos.action.BUTTON_GUIDE").putExtra("org.hypnos.extra.FROM",
  "firstrun").addFlags(FLAG_ACTIVITY_NEW_TASK))` (`FirstRunActivity.ACTION_GUIDE`, `EXTRA_FROM`), implicit, right
  after the first run has ended.
- Whoever shows the guide declares an **exported** activity with `<action
  android:name="org.hypnos.action.BUTTON_GUIDE"/>` and `<category android:name="android.intent.category.DEFAULT"/>`.
  ThorMenu's activities are not exported today; this one must be.
- Until something answers (`PackageManager.resolveActivity`), the row "Show the button guide" is not shown and the
  last page has "Start playing" only. Nothing else changes when the guide arrives.

## Tests and pictures

`sh android/launcher/tests/firstrun-test.sh` (found by the validator's host tests): the state machine (145 checks);
the view driven with the pad and by touch (33 checks); `onDraw` 0 bytes per frame over 566 frames of every page and
motion, with a control run; 14 text and surface pairs at 4.5:1 or more in two palettes; with `ANDROID_JAR`, the whole
app compiled against the SDK. `PREVIEW_OUT=<dir>` renders each page and state (`firstrun-r3-*.png`), `PREVIEW_FILM=<dir>`
the pages walked through at 60 fps. Host renders of the real `onDraw` with made-up networks and a made-up card; not
device screenshots.

Round 3: the pages honour the system's font scale (the rows, the foot and the left column grow; the title at most
1.35x; a long network or card name gives way to the row's label, a value cut to a few letters is dropped);
`FirstRunPreview robust` checks every page at 0.85, 1, 1.3 and 2 with long names (21 checks). Each page is an
`AccessibilityNodeProvider`: its title (a heading, "Step n of 5"), its words, the list of its rows in view
(switches, choices and actions, their values as state; a time zone list of 489 is the dozen rows in view, not 489
nodes), Back and Skip; the pad's focus and TalkBack's in step and a ring of its own where they differ.
`FirstRunPreview a11y` checks the trees at font scale 1 and 2, 48 dp targets, the switch's click, the focus, Skip;
`PREVIEW_A11Y=<dir>` writes each page's tree and an outlined render. (Round 3 polled the Wi-Fi and storage pages
every 1.5 s; round 5 replaced it, below.)

Round 4: every word is a string resource (`strings_firstrun.xml`, 52; the model's titles and bodies are ids read
through `FirstRun.Host.word`, so `FirstRunTest` reads the same XML), sizes and GMT offsets in the locale's digits,
network and card names isolated in sentences. Right to left the page is mirrored (the rows' column on the left, the
switches and chevrons mirrored, the foot's keys swapped) with the words, the HypnOS mark and the tick the right way
round. `FirstRunPreview locales` checks every page in en-XA and ar-XB at font scale 1 and 1.3 and, right to left with
the en words, each page the left-to-right one reflected item by item within 1 px (362 items, 184 TalkBack boxes), with
a control; `FirstRunPreview hightext` checks High contrast text: 362 words pure white or black, outlined, 7:1 or
more around them (the lowest 8.1:1). `PREVIEW_LOCALES` and `PREVIEW_HIGHTEXT` write the renders.

Round 5:
- **Told, not polled.** The pages are told what changed (`FirstRunWatch`): Wi-Fi's state and network broadcasts
  (not exported) and a `NetworkCallback` for Wi-Fi while the Wi-Fi page is in front, the storage volumes' callback
  while the storage page is; a scan every 10 s only on the Wi-Fi page with Wi-Fi on (as Settings' picker: the
  helper's scan asks for one, so its result broadcast would loop); a join's timeout is one timer. Nothing runs while
  paused or on the other pages. `FirstRunTest` drives 2000 random changes and checks the registrations balance.
- **Process death.** The page and each page's row (by id and argument) are saved in the Bundle and found again once
  that page's data is reported; `FirstRunPreview lifecycle` makes every page again from the Bundle alone and compares
  the frames to the pixel (10 frames), with a control; a new language is told in place, a new density or font scale
  remakes the view on the same page and row.
- **Languages.** `strings_firstrun.xml` is in de, es, fr, it, pt-rBR, ru, pl, tr, ja, ko, zh-rCN and ar,
  **machine-made, needing a native speaker's review** (launcher.md, "Languages and the lifecycle").
  `FirstRunPreview languages` draws every page and every card state in the 12 at font scale 1 and 1.3 (240 pages,
  960 checks: the words, none in English, none cut short, the step on the right in Arabic); `PREVIEW_LANGUAGES=<dir>`
  writes a contact sheet per language. Card names are put into rows with a colon in Russian, Polish and Turkish so no
  case ending is needed.

## Not checked on a device

Everything here was compiled against the public SDK and run on a PC; none of it has run on a Thor.

- `HypnosFirstRun`'s hidden-API calls (`LocalePicker`, `StorageManager.getDisks`/`partitionPublic`,
  `WifiManager.connect`) are as read in lineage-24.0, compiled against stand-ins, never executed.
- That the launcher's platform signature is granted `org.hypnos.permission.FIRSTRUN` (declared by the helper,
  `signature|privileged`), and that `ContentResolver.call` reaches it at first boot before the user's storage unlocks
  (both are on /system_ext; the helper's preferences are device-protected).
- `Settings.Panel.ACTION_WIFI` opening over an activity on the top screen, and where its keyboard appears on two
  screens.
- The 1.5 s after Home's first resume against the boot animation's end: if the pages start under the last frames of
  the animation, only their fade-in is missed.
- A card's `description` and `size` as vold reports them for the Thor's slot.
- Round 6: a real keyboard's, mouse's and Bluetooth controller's events on the first run (hover only reaches the
  view while no TalkBack touch exploration takes it first).
- Round 5: the Wi-Fi broadcasts, the `NetworkCallback` and `StorageManager.registerStorageVolumeCallback` arriving as
  the stand-ins say (a card put in or taken out while the storage page is up; Wi-Fi joined from the panel).
- Round 5: the page and row coming back after the launcher's process is killed in the background (`adb shell am
  kill` while another app is in front, then back).
