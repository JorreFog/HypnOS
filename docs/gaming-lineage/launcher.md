# HypnosLauncher: the gaming ROM's own launcher

`android/launcher`, package `org.hypnos.launcher`. HOME on the top screen (`.HomeActivity`, display 0, 1920x1080),
SECONDARY_HOME on the bottom screen (`.BottomActivity`, display 1, 1240x1080) and on a TV when one is plugged in.
Plain Java views drawn in the style of Android 17 (Material 3 Expressive). There is no native code and there are no
libraries. It is built from source by Soong (`android/launcher/Android.bp`), and the same sources build with Gradle
for a sideloaded copy.

**State: compiled and tested on a PC, never built in a LineageOS tree, never run on a Thor or any Android device.**
The checks that were made are listed under "Verified" below.

## Switch

`HYPNOS_LAUNCHER` in `lineage_hypnos_thor.mk` (`?= hypnos`, the default) picks it. `android/product/gaming/launcher.mk`
installs `HypnosLauncher`, its privapp xml and `HypnosLauncherFrameworksOverlay`, and compiles it with `speed`.
`HYPNOS_LAUNCHER=cocoon` installs Cocoon instead (`cocoon.md`); then nothing of HypnosLauncher is built.
`perf.mk`'s speed-compiled app list follows the same switch. The product needs nothing more than that one line.

## Look

Both screens are dark by default and take their colors from the system's dynamic palettes
(`android.R.color.system_*_dark`, API 34 and later: the wallpaper's or the theme's seed). `Tokens.java` maps them to the
Material 3 roles: primary, on-primary, primary/secondary/tertiary containers, surface and the five surface-container
levels, on-surface, on-surface-variant, outline. On a PC, or with no palette, a fixed fallback is used: the HypnOS
violet scheme (`branding/hypnos/make-palette.py`). On the device the default wallpaper gives the same violet
(`android/product/gaming/branding.mk`).

- Shapes: 28dp containers and sheets, full pills for buttons, tabs, chips of the bar and the search field, 8dp
  chips and system badges. Tiles are 16dp and grow to 24dp when focused.
- Type: one scale (display, headline, title, label, body) in the system font. See "Visual design" below.
- Motion: Material 3 Expressive, as Compose Material 3 implements it, the same as the boot animation and the Thor
  menu. See "Motion" below.
- Focus: the focused thing is much bigger than its neighbours, with a 3dp primary ring, a 3dp gap and a soft glow
  in the primary color. It is the same for gamepad and touch (a tap moves it, then opens). A touch (a tap or a
  swipe) hides the ring until the next key, on both screens; a reload of the lists under it (a game's play time
  recorded, a task list polled) does not bring it back.
- System glyphs and colors (`Systems.java`): each system has a short code ("GBA"), one of twelve small glyphs drawn
  as paths (handheld, disc, cube, dual screen, console, arcade, computer and the tabs' own) and one of six pastel
  accents (`Tokens.ACCENTS`). They mark its tab, its badge in the hero and its tiles without art.

### Top screen (HomeActivity, `TopView`): the spotlight carousel

The focused game's picture is the whole scene. Over it, from the top:

- The bar: the HypnOS mark, then a strip of tabs between L1 and R1 badges, and at the right the short date
  ("Sun, Dec 6", in the locale's order, quieter than the clock), the clock, Wi-Fi, the battery and the player's
  avatar: the first letter of the player's name in a ring (`player = <name>` in the card's `settings.conf`, else
  the device user's name from Android's Multiple users, read once on a thread, unless it is still the system's
  stand-in "Owner"); with no name, the HypnOS 9-sided cookie as an outline instead of a letter. The tabs are "Jump back in" (the ten games played last),
  "Favourites" (only when there are some), "Recently added" (the ten newest files, for a week after something new
  came: see "Recently added" below), one tab per system that has games, and "Dock" (the pinned apps). The
  shown tab is an open pill with its glyph and name; the others are round, with their glyph alone. L1 and R1 move
  to the tab before and after, and go round at the ends. A long strip scrolls to keep the shown tab in view; a tab
  part past its end fades out. When a tab comes or goes on screen (the first games, a first favourite, an app
  pinned), the strip before fades out and the new one fades in.
- The hero: the system's badge and name, the game's name in the display size (57sp, smaller when long, then two
  lines), a filled pill that says what A does ("Resume" in Jump back in, "Play" in a system's tab, "Open" for an
  app; a tap on it does the same), then chips: the focus's place in the row ("3 / 12"; in a system's row of more
  than two screens its letter too, "M · 140 / 412"), the play time, and a star when it is a favourite.
- The row: the shown tab's games as one row of box art, 112dp tall, the focused one 184dp with the ring and glow. A
  cover keeps its proportion. A game without art is a plate in its system's tone with the system's glyph and the
  game's name on up to two lines. A favourite has a small star on its tile.
- The foot: what the buttons do where the focus is: A Resume / Play / Open, X Details, Y Favourite (or
  Unfavourite), START Options; at the right, SELECT Apps and L1 R1 System, and on a row longer than the screen
  L2 R2 Page, then (a system's row of more than two screens) a D-pad disc with "Letter", then L3 Sort (a shelf of
  games) and R3 Last game (any tab but Jump back in), each only when the foot has room for it between the two sides
  with every hint before it keeping its words (`TopView.hints` measures).
- The scene behind: the focused game's screenshot (`media/snap/<name>.png|jpg` beside its file, where `media/box`
  has its cover, else its title screen in `media/title`) over the whole screen, once the focus has rested on it;
  a game without one gets its cover stretched over the scene instead, softer. Scrims at the left, top and foot
  keep the words readable (see "Visual design").
- X on a game opens its page (`TopView.drawPage`, the facts from `GamePage`): the home screen dims under the
  game's screenshot, a panel rises along the foot, and the game's cover flies out of the row to stand out of the
  panel's top at the left. In the panel: the system's badge and name, the game's name (one line of 36sp, or two
  of 24sp), its play time and when it was played last ("Last played 3 days ago", "Never played"), then a row of
  pills: **Play** (or Resume), **Favourite** / Unfavourite (with a star), **Performance · <value>** (Default,
  Power saving, Balanced, High, Max: the per-game profile in hypnos-hwd, below), **Emulator · <name>** (only when
  its system has more than one installed way to start), **Hide**. Left and right move between the pills (the
  chosen one's primary plate glides), A acts, Y marks the favourite from anywhere on the page, B (or X) goes back
  to the row with the focus where it was. A tap on a pill acts; a tap on the picture above the panel goes back.
  Favourites are kept in the preference `favourites` (`<system>/<file>` each).
  - Performance: hypnos-hwd keys a profile by package (`PROFILE GET` / `PROFILE SET <package> perf=<value>
    gpuboost=...`, `docs/gaming-lineage/gaming.md`), so the value belongs to the game's emulator (its launch.conf
    package, with this game's emulator choice) and holds for the other games it starts too; it is the same
    profile the Thor menu's performance row edits while that game plays. "Max" also sets `gpuboost=on`, as the
    menu does; "Default" removes the key (the owner's setting). Asked on a thread when the page opens; without
    an answer from hwd (no daemon) the pill is left out.
  - Emulator: the system's launch.conf entry and its `[<system>.<variant>]` variants whose package is installed
    (`LaunchTable.variants`, named by the app's label); A takes the next one, for this game alone (the preference
    `emu.<system>/<file>`, which `Games.launch` reads before `settings.conf`'s `launch.<system>`).
  - Hide: the game leaves every tab and the bottom screen's search (the preference `hidden`, `<system>/<file>`
    each); the page closes with the cover fading where it was, and the focus is on the next game. The options
    sheet then has "Show hidden games (n)", which shows them all again.
- START opens the options as a sheet at the right: the long date, then "Rescan games" (reads the library again),
  "Sort and filter" (the shelf it opened over, if it is one), "Collections", "Game backdrops: On / Off" (the
  preference `backdrop`), "Screen care: On / Off", "Show hidden games (n)" while some are hidden, "Backup and
  restore", "HypnOS settings" (the Thor menu's hub, on the bottom screen) and "Android settings"; in safe mode
  "Restart normally" first and no Sort and filter or Collections. A row is acted on by what it is, not its place
  (`HomeActivity.optionIds`), so a row added to the sheet changes no other. B goes up a level from a menu below the
  options, and from the options (or X, START, a tap beside the sheet) closes it. Whatever changes the rows while the
  sheet is open (a restore, HypnOS settings' backdrop switch, a library read) shows in it at once (`HomeActivity.fill`).
- A start that fails: the hero's chips give way for 5 s to one chip in the error color saying why in a few words
  ("No emulator for Dreamcast", "The game's file is gone", "The emulator can't open it", "Closed as it
  started"), with an alert glyph; where there is a way to set it up (the emulator's page in an installed app
  store, `market://details`), the action pill reads "A Set up" meanwhile and A opens it. Moving the focus takes
  the chip away. The long reason is logged. A game started from the bottom screen's search says it here too.
- The dock's tab: the pinned apps as round icons, the focused one bigger and morphed into the 9-sided cookie. Its
  hero: an APP badge and "Pinned to the dock", the app's name, A Open and its place; at the right, where a game's
  screenshot shows, the focused app's icon on a large expressive shape (soft burst, 4-sided cookie, sunny,
  pentagon by its place) in a quiet tone of the icon's colour. A move morphs the shape into the next app's and
  turns it a little the way the focus went, the icon before going out before the new one grows in.
  Defaults: Settings, Files, the camera (Aperture or Camera2), music, the store and RetroArch, whichever are
  installed, at most six. X or a long press on an app in the bottom screen's Apps grid pins or unpins it.
- With no games at all, a panel says where games go, then the games folder really used ("Games folder: SD
  card/roms" or "Internal storage/roms", from `Core.pickStorage`) and a filled pill "A Rescan" (A or a tap reads
  the library again; the foot says A Rescan); START Options is still there, and the dock's tab if apps are pinned.
- Recently added: the ten newest files (by their time on the card, `Library.newest`), shown as a tab after
  Favourites for a week after something new came: the library read with more games than the last read, or a file
  newer than any before (`GamePage.arrived`; the preferences `addedCount`, `addedTop`, `addedAt`). The first read
  of a library counts as new. Files copied with their old times kept (some copy tools do) and no more games than
  before (one swapped for another) are not seen as new.
- Keys: left and right move along the row (the left stick too, through the framework's joystick-to-D-pad
  translation); held, they go faster: one tile per repeat, two after 8 repeats (about 0.4 s of repeats), four after
  24. While a key is held the row glides flat: every tile at its rest size and none dimmed, the ring at a rest
  tile's size held still at the focus's place as the tiles stream under it; let go, the row glides on to the
  focused tile, which then grows with the ring. L2 and R2 move a screen of tiles (as many as fit at rest) back or on, stopping at the ends. Up and down, in
  a system's row of more than two screens (A to Z, as `Library` sorts it), jump to the first game of the next
  letter, or of this letter and then the one before ("#" groups the names that start with a digit or a sign);
  elsewhere they do nothing (there is one row). L1 and R1 change the tab, A opens, X details, Y favourite, START
  (or Menu) options, L3 the shelf's sort and filter, R3 the game played last (or back to the one running), SELECT
  goes to the bottom screen. B closes a sheet; at the root it goes back to the game running, if one is (`Keys.back`). Touch: tap a tile, a tab or the action pill; swipe along the row to move, and above the row to
  change the tab. L2 and R2 come as keys only while the triggers send key events (the pad's trigger mode digital
  or both, `parity.md`); in analog-only mode they send axes alone and do nothing here.

### Top screen: TalkBack, Switch Access and the font scale

The top screen is one custom `View`, so it describes itself to accessibility services through a platform
`AccessibilityNodeProvider` (`Nodes.java`, no AndroidX; the bottom screen's views share it): a tree of virtual nodes
rebuilt whenever what is shown changes, never while drawing.

- The tree: the strip of tabs (`TabWidget`, a 1-row collection, each tab an `ActionBar$Tab` with its count as its
  state, the shown one selected), the status as one sentence ("9:41, Sun, Dec 6, Wi-Fi signal 4 of 4, battery 82%"),
  the hero's name as a heading, its action button, its place ("1 of 6, 12 h played"), the shown row as a
  `HorizontalScrollView` collection of its cards on the screen (each a button read as name, system, play time, with
  Details and Favourite as custom actions, its index in the row), and the hint bar as one line. The game page, the
  options sheet (switches and choices, its pane title), the dock, an error chip (a polite live region) and the
  empty panel (its Rescan button) have theirs. `android/launcher/tests/preview.sh` writes each state's tree with
  `PREVIEW_A11Y=<dir>` (`a11y-<state>.txt` and the screen with each node outlined).
- Two focuses kept in step: TalkBack's focus moving onto a card moves the pad's focus there (and the carousel), and a
  pad move moves TalkBack's. Where TalkBack stands on something the pad cannot (a tab, the hero's words) a ring of
  its own is drawn around it, in the text's colour. Tab and page changes are announced through the pane title; a
  list's change through one content-changed event, at most every 100 ms. Hovering (touch exploration) finds the
  node under the finger.
- Every node that acts is at least 48 dp each way (a tab's or action's touch box reaches past its pill, the Rescan
  button is 48 dp tall).
- The font scale (Settings, Display, Font size, 0.85 to 2) is read at start and applied as Android 14 does, not
  linearly (`Draw.scaled`: small words grow by the whole scale, a 57 sp headline by much less). The bar and the hint
  bar grow to 1.3x at most (their height is fixed); a card's name and a system's badge are capped to their card.
  The options' rows, the game page's lines and the empty panel's sentence move apart and grow their panels as the
  text grows. Names are cut between characters, never inside one (emoji), and a word longer than its line (German
  names) is broken with a hyphen. The hero's name steps down the type scale before it wraps or cuts (display large,
  medium, small on one line; headline large, medium, small on two; at font scale 2, where those sizes come within
  10% of each other, three lines of headline small, the system line lifted 56 dp): a 64-character title is whole at
  every scale.
- Checked on a PC: `TopA11y` (43 checks: every node labelled and in bounds, roles, actions, the two focuses, events,
  48 dp targets, no allocation per frame with TalkBack on) and `TopStress` (38 checks at font scales 0.85, 1, 1.3
  and 2 with 64-character titles, long systems and German words, 0, 1 and 2000 games, missing and 4000 px covers,
  12 and 24 hour clocks, the battery at 0, 5 and 100 and charging). `PREVIEW_STRESS=<dir>` renders each case.

### Top screen: languages, right to left and high contrast text

The launcher's words are string resources, not Java literals:

- `res/values/strings.xml` holds only the words both screens use (Home, Games, Apps, Play, Back, On and Off, the
  `count_games` and `count_apps` plurals) and the names never translated (`translatable="false"`: HypnOS, the Thor,
  the buttons A, B, X, Y, L1, R1, L2, R2, SELECT, START). Each screen has its own file so the two screens never edit
  one: `strings_top.xml` (the top screen, `top_` names), `strings_bottom.xml` and `strings_firstrun.xml`. Every string
  has a translator comment; sentences with a value use `%1$s`/`%1$d` placeholders; counts are `<plurals>` (one and
  other in English; Arabic's six forms work, the host picks them by CLDR's rules).
- The top screen: 65 strings and 4 plurals in `strings_top.xml` (the row and tab names, the status' spoken sentence,
  play time as plurals of hours, minutes and times, the empty panel, the start errors and their toasts, the game
  page, the options). Numbers and percentages go through `NumberFormat` for the locale (Arabic-Indic digits in ar),
  dates through `DateFormat.getBestDateTimePattern` (`EEEEMMMMd`, `EEEMMMd`), the clock follows the 12/24 hour
  setting. All of it is resolved once per configuration change (`TopView.words()`, `onConfigurationChanged`;
  `HomeActivity` gives the rows and options again), never while drawing. Rows and options are kept by id, not by
  their (now translated) title. The long reason a start failed is logged; the chip says it in the language.
- A system's name inside a sentence of the other direction is wrapped in Unicode isolates (`Lang.isolate`: FSI ...
  PDI) where it is drawn; TalkBack gets the plain words.
- Right to left (an Arabic or Hebrew locale, or Developer options' Force RTL; `android:supportsRtl`): the frame is
  drawn through a mirror (`canvas.scale(-1, 1)`), so every place, gap and slide is reflected, and words and pictures
  are turned back where they are drawn (`Draw.mirrored`: text around its own advance, a picture around its own
  rectangle): box art and screenshots are never mirrored, nor the HypnOS mark. The pad follows what the eye sees:
  left goes to the card on the left (the next one), L1/R1 and L2/R2 swap, page up and down do not; touches and the
  accessibility nodes' bounds are mirrored too, and the strip's end glyphs read R1 ... L1.
- High contrast text (Settings, Accessibility, `AccessibilityManager.isHighTextContrastEnabled` by reflection, else
  `Settings.Secure` `high_text_contrast_enabled`): every word is drawn pure black or white, whichever is nearer its
  colour, over an outline of the other (4 px + 4% of the size, as hwui does), in both palettes; read at start and on
  every resume.
- The foot fits longer words: first its right group drops its words (the buttons stay), then the least needed hints
  go; TalkBack still hears every hint.
- Checked on a PC (`TopLang`, 218 checks, in `preview.sh`): en-XA (accented, about 40% longer, generated by the host
  from the real XML) and ar-XB (right to left, reversed) at font scales 1 and 1.3, eight states, both palettes:
  nothing over, off the screen or cut mid-character, no English left on screen or in TalkBack; Force RTL equal to the
  left to right layout reflected item by item within 1 px (the nodes too, L1/R1 allowlisted); the pad's sides in
  ar-XB; high contrast: every word logged pure black or white, the pairs at 7:1 or more (word over outline 21:1).
  `tests/java/Literals` fails the build on a drawn or spoken literal left in the top screen's classes (allowlist
  `tests/strings-allowed.txt`, lines marked "(not shown").
  `StringsTest` (15) checks the host's XML reading, aapt2's escapes, en-XA, ar-XB, the plurals and the direction.
  `PREVIEW_LANG=<dir>` renders the contact sheets (`lang-en-XA.png`, `lang-ar-XB.png`, `lang-hc.png`).

#### Real languages

**The translations are machine-made and need a native speaker's review before a release.** Each file says so at
its top. The shared words (`strings.xml`) and the top screen's (`strings_top.xml`) are in 12 languages, 84 strings
and plurals each (1008 in all):

| folder | language | | folder | language |
|---|---|---|---|---|
| `values-de` | German | | `values-ru` | Russian |
| `values-es` | Spanish | | `values-pl` | Polish |
| `values-fr` | French | | `values-tr` | Turkish |
| `values-it` | Italian | | `values-ja` | Japanese |
| `values-pt-rBR` | Portuguese (Brazil) | | `values-ko` | Korean |
| `values-zh-rCN` | Chinese (Simplified) | | `values-ar` | Arabic |

(`strings_bottom.xml` and `strings_firstrun.xml` are the bottom screen's and the first run's: their own section.)

- Wording follows the platform's own translations: Wi-Fi as Android says it (WLAN in German and Chinese), the
  system's words for Home and Settings; product, button and system names are never translated, nor the `roms`
  folder's name. Short where the comment gives little room (a performance pill: "Режим" in Russian, not
  "Производительность"; a value pill: "Économie", "Ahorro").
- Plurals give every CLDR category the language needs: ar zero/one/two/few/many/other, ru and pl one/few/many/other,
  fr/es/it/pt one/many/other, de/tr one/other, ja/ko/zh other only; where "one" covers more than 1 (ru's 21, fr's 0)
  the count is in it.
- The date beside the clock and in the options sheet goes through the locale (`Lang.date`: the locale's best pattern
  for `EEEMMMd` and `EEEEMMMMd`; `Lang.time`), on the device in `Status` and on the host alike ("So., 6. Dez.",
  "12月6日(日)", "الأحد، ٦ ديسمبر"). Game names and the made-up library stay as they are, as on a device.
- The game page's pills, too long for the panel (a long language at a large font size), first get tighter, then the
  values lose their names, then Favourite shows its star alone (an icon chip; TalkBack and the foot still say it), and
  only then is the emulator's name cut. The tab strip and the foot never cut a word: the foot sheds whole hints.
- Checked on a PC: `tests/java/Translations` (`run.sh`, 5460 checks): every translatable default string translated in
  every language, no unknown names, the same placeholders by number and type, exactly the CLDR plural categories,
  nothing left word for word English unless `tests/translations-allowed.txt` allows it (Dock, App, Details, System,
  Emulator: the language's own word). `TopLang` renders each language at font scale 1 and 1.3, both palettes, every
  state: nothing over, off the screen or cut mid-character, every word in letters the host has, none of the screen's
  English left (drawn or said), no word of the strip, the foot or the page cut with an ellipsis (the pseudo-locales
  too), the date in the language, right to left only in Arabic with the pad's sides as in ar-XB. The host draws CJK,
  Arabic and Cyrillic in fallback fonts from `/usr/share/fonts` (Noto, DejaVu Sans, WenQuanYi Zen Hei, IPAGothic;
  `-Dfont.fallback=` names others), shaped and in bidi order as Android's font fallback does (the shim's `Typeface`;
  tests only). `PREVIEW_LANG=<dir>` also writes `lang-<tag>.png` (every state at 1 and 1.3) and `lang-all.png`.

### Top screen: surviving the lifecycle

- **Process death.** Home saves a small Bundle (`TopView.save`: the tab by its id, the focused game by its name and
  system, each tab's focus, the game page and its pill, the options sheet and its row; names and numbers only, never
  a picture) and `onCreate` gives it back (`TopView.restore`) before the library is read: it waits for the tab it
  names and is applied at rest, so the screen is as it was rather than moving to it. Home is `stateNotNeeded`, so the
  same state is also kept in the preferences with the boot it was made in (the system's boot count,
  `Settings.Global.BOOT_COUNT`, which the network's setting of the clock never moves): the process ended in the
  background comes back to it, a new boot starts as a boot does. A sheet comes back as the one it opened for (L3's
  sort as itself, on its row); a menu further down the options (Collections, Backup), which `HomeMenus` doesn't keep,
  comes back as the options on their first row.
- **Configuration changes while running.** The language and the direction in place (the open game page's facts
  asked for again in the new language). The font size, the display size
  and the dark theme (`fontScale`, `density`, `uiMode` in `configChanges`) make the view again in place in the same
  activity, carrying its state; the old view's listener lets go of what it posted (`Listener.gone`: the backdrop's
  and the stick lights' runnables) and the view takes back its error chip's end when it leaves its window. High
  contrast text is read on every resume, in place.
- **The other screen.** Home listens to the displays from onStart to onStop: the bottom panel turned off (its
  display's state OFF), gone, or an external or virtual display plugged in: Select and its hint are offered only while
  a screen is on to go to (`Screens.other`, `Core.bottomOn`), and the bottom screen's activity is started again when
  its display comes back.
- Checked on a PC: `TopLife` (`preview.sh`, 158 checks): each of six states saved, a fresh view made from the Bundle
  (the library given at once, and in two steps), the same state and the same frame (every word within 1 px), and a
  control without the Bundle that differs; the language to German, Arabic and back, Force RTL, high contrast, font
  scale 1.3, density 2.5 and the other palette while on the page or the sheet: the state kept, no English word left
  after German, a change told twice changes nothing more, the old view with nothing posted; Select's hint drawn and
  said through nine display changes. `tests/java/LifecycleTest` (`run.sh`, 64 checks): the other screen through ten
  display lists, and every receiver, display listener, network callback, library and status listener and posted
  runnable of Home and its helpers given back, in onStop or onDestroy as registered. `PREVIEW_LIFE=<dir>`:
  `life-<state>.png`, before and after a process death side by side.

### Top screen: every kind of input

The pad is not the only way in. `Input.java` (plain Java, shared by both screens: `tests/java/InputTest`) holds the
table; Home applies it before anything else takes a key (`HomeActivity.dispatchKeyEvent` -> `TopView.keyboard`).

| Action | Thor pad / other pads | Keyboard | Mouse or trackpad | Touch |
|---|---|---|---|---|
| move along the row | D-pad, left stick (Android's synthetic D-pad keys, with repeat) | arrows; Tab / Shift+Tab (the next / the one before, also right to left) | wheel or two-finger scroll, one notch a tile, on the row's spring | swipe |
| first / last | - | Home / End (the row, the page's pills, the sheet's rows) | - | - |
| a screen back / on | L2 / R2, or an analog trigger past half way | Page Up / Page Down | - | - |
| tab before / next | L1 / R1 | Ctrl+Shift+Tab / Ctrl+Tab | click a tab | tap a tab |
| start, choose | A | Enter, Space | click | tap |
| back | B | Esc | - | tap outside the page or sheet |
| the game's page (its options) | X | Shift+F10 (the context-menu key convention) | right click on the tile | long press on the tile |
| favourite | Y | Ctrl+D (the bookmark convention) | the page's pill | the page's pill |
| options | Start | the Menu key | right click elsewhere | long press elsewhere |
| the other screen | Select | F6 (the next-pane convention) | - | - |
| the shelf's sort and filter | L3 | Ctrl+S | the options' row | the options' row |
| the game played last, or back to the one running | R3 | Ctrl+R | - | - |
| jump to a game | - | type its first letter or digit | - | - |

- **Other pads.** Xbox, PlayStation and Switch-layout controllers reach Home through Android's standard
  `KEYCODE_BUTTON_*` and axes, the same codes as the Thor's pad, so they do the same. Analog triggers
  (`AXIS_LTRIGGER`/`AXIS_BRAKE`, `AXIS_RTRIGGER`/`AXIS_GAS`) are L2 and R2 past half way, let go under 0.3
  (`Input.Trigger`); a pad that sends the L2/R2 key as well (a PlayStation pad) pages once, not twice. The sticks and
  the hat are left to Android (`onGenericMotionEvent` does not take them), which turns them into D-pad keys with
  repeat. The A/B and X/Y swap (`hypnos-hwd`, `abxy=1`) applies to the Thor's own pad below Android, so Home sees
  the swapped buttons already; another pad is not swapped (Android has no system-wide swap for it), and the foot's
  glyphs name Android's codes. A pad's Home/Guide/PS button: when its key layout makes it `KEYCODE_BUTTON_MODE`
  (as the key layouts of many Xbox and PlayStation pads do; not checked on real pads) `Keys.key` hands it to `ThorButton`, as the Thor's mode
  button; when it is `KEYCODE_HOME` it is the system's Home, which Home already handles.
- **The mouse.** Hovering is a state layer (8% of the text colour, M3's hover) with a quiet outline on what a click
  acts on (the tabs, the tiles, the action pill, Rescan, the page's pills, the sheet's rows), fading in and out on
  the effects spring; it is not the focus: the pad's ring stays where it was until a click. The pointer is the
  platform's hand (`PointerIcon.TYPE_HAND`) over the same things. A right click does what a long press does.
- **Touch.** As before (48 dp targets), plus a long press (400 ms, the platform's timeout) for the options.
- **The foot.** It names the pad's buttons; after a keyboard's key, that key ("Enter", "Esc", "Ctrl+Tab", "PgUp",
  in the language's keycap words: `key_*` in `strings.xml`, 12 languages); after the mouse, nothing (the Android and
  Steam convention); on the pad's next press its glyphs again. A touch keeps the pad's. The change is a fade through
  (out on the fast effects spring, the words changed, in), so the two sets never show together and nothing else
  moves. The kind is the input's own (`Input.kindOfKey`, `kindOfMotion`): a key from an alphabetic keyboard, a
  pointer from a mouse or a trackpad; the Thor's volume and power keys (gpio keys) change nothing.
- Checked on a PC: `TopInput` (`preview.sh`, 70 checks, driving real `KeyEvent`s and `MotionEvent`s with their
  sources, devices, buttons and axes): the same action by the pad, a keyboard, a mouse and touch lands in the same
  state (a game's page, a game started, the options sheet's row); Home/End, Page Up/Down against R2, a letter typed,
  Esc, Ctrl+D, Tab right to left; an Xbox pad's buttons, triggers (a third in nothing, past half one page, held one,
  again another), a PlayStation pad's key and axis paging once, the stick not taken; hover's layer and the hand, not
  the focus; the foot's fade with no frame showing both sets, nothing for a mouse, the pad's again; 0 bytes per frame
  through all of it (`-Xint`, with a control that must see allocations). `tests/java/InputTest` (81 checks): the
  table both ways.

### Top screen: screen care for the AMOLED panels

Parity row `display.oled_care`. What lineage-24.0 has: frameworks/base's `config_enableBurnInProtection` (false;
it only shifts the ambient display, which the Thor does not use), LiveDisplay (`vendor.lineage.livedisplay-service.sdm`
from qcs8550-common: colour modes and picture adjustment, nothing against burn-in) and Dreams, which HypnOS turns off
on purpose (`android/product/overlay/HypnosFrameworks`: a screensaver would keep the SoC awake rather than let the
handheld sleep; BasicDreams is stripped). So the launcher does it, where the static pixels are (`Care.java`):

- **The shift.** The bar (mark, tabs, clock, status, player) and the foot never change place, so they move along a
  slow orbit: every idle minute one step of at most 2 px each way, never more than 4 px from their place (a
  Lissajous figure of 11 by 13 minutes, so it visits ~100 places and spends as long on each side), each step a glide
  on the slow spatial spring (at most 1 px a frame). The hero, the covers and the backdrop change with the focus and
  need none. Right to left it is mirrored with the frame.
- **The dim.** After two minutes without input Home dims (black at 70% over it on the slow effects spring: an OLED's
  black is its pixels off), well before HypnOS's screen-off (5 minutes, `def_screen_off_timeout`). The first input,
  any kind, only wakes it: nothing under it acts. The Thor button still opens its menu.
- **Off.** Home's options sheet (Start): "Screen care: On/Off", a switch for TalkBack; the preference `screenCare`
  is kept across reboots. Off, the bar and the foot glide back and the dim goes. With "Show hidden games" too the
  sheet has six rows; at a large font size they no longer fit under its heading and scroll with the chosen row (each
  one whole in view; `TopInput` checks font scales 1, 1.3 and 2).
- Each step is taken at the clock's next whole minute after it is due (`Care.onMinute`), in the same wake as the
  clock's change on the bar.
- Every input counts as activity (`dispatchKeyEvent`, `dispatchTouchEvent`, `dispatchGenericMotionEvent`, the keys
  `Keys` takes first too); the clock runs only while Home is started (`careTick`, posted and removed in pairs).
- Checked on a PC: `tests/java/CareTest` (15 checks: the orbit's bounds, step size, sides and repeat; the idle
  times), `TopInput` (the clock and the foot's hint moved by exactly the orbit's step and the hero not; a step glides;
  off puts them back; dimmed, a key, a touch, the wheel only wake; the mouse wakes), `LifecycleTest` (the care clock
  removed when posted).

### Top screen: the frame budget, cold start and memory

**The harness** (`tests/java/Budget.java`, shared with the bottom screen). Each `onDraw`, and each key as
`HomeActivity.dispatchKeyEvent` hands it on (`keyboard`, `wakeBy`, `onKeyDown`), is timed on two clocks: the thread's
CPU time and the wall clock. The JVM is pinned to one core (`$budget`, `taskset -c 0`, in `run.sh` and `preview.sh`)
and `Budget.squeeze()` starts a busy sibling process on that core (it stops with the test, or by itself once the JVM
is gone). A film runs cold once (the interpreter and the JIT: reported, never checked), three more times to warm up,
then five times measured and pooled: p50, p95, p99, worst, and the spread of the runs' p99s. The check: the CPU p99
within a quarter of the frame (`Budget.MARGIN`: 2.08 ms at 120 Hz, 4.17 ms at 60 Hz), the rest being the game's.
The wall clock is printed, not checked: it is the host scheduler's slices (up to 13 ms when other tests share the
core), not the frame's work. `BudgetTest` checks that a 3 ms frame fails (the check is not blind).

What it proves and what it does not: the views draw on a canvas that records nothing, so the numbers are the UI
thread's own logic (springs, layout, text widths, the windowed row) on a JVM, under a hostile core. They do not include
recording the display list (about 110 draw calls a frame), RenderThread, the GPU, ART on a Cortex-A510, or thermal
limits. They are for comparing two versions on one PC and for catching a path that grows (5000 games, a held key).

`TopBudget` (5000 games in one A to Z row, the Thor's density, real text metrics; `PREVIEW_BUDGET=<dir>` writes CSVs
and charts):

| Film (120 Hz) | Frames: CPU p50 / p99 / worst (ms) | Keys: p99 (ms) | Input to settle |
|---|---|---|---|
| hero: a move at a time, the words crossfading, the backdrop arriving | 0.008 / 0.059 / 0.17 | 0.26 | 50 frames (417 ms) |
| page: the game page opened (the cover's flight), a pill, closed | 0.008 / 0.044 / 0.14 | 0.27 | 53 frames |
| held: right held 3 s over 5000 (repeats every 50 ms), landed; R2 and L2 | 0.007 / 0.025 / 0.11 | 0.11 | 55 frames |
| letters: down and up by letter | 0.007 / 0.024 / 0.11 | 0.17 | 69 frames |
| tabs: R1 and L1 | 0.007 / 0.079 / 0.26 | 0.18 | 55 frames |
| care: five steps, the dim, a key that only wakes | 0.006 / 0.012 / 0.05 | 0.002 | 31 frames |

Every key asks for the next frame as it is taken (its effect is in the very next frame). Spread of the runs' p99s:
1.2x to 2.1x. A screen care step draws 35 frames (0.29 s), 0.2 ms of the UI thread a step.

`TopCovers`: 24 scraped-style covers (PNG thumbnails, JPEG scans up to 1500x2000) synced and dropped from the page
cache (`dd iflag=nocache`), decoded by `Decode.cover` for the 424 px card: 16.6 ms p50, 38 ms p99 on javax.imageio
(the worker's time, not Skia's). A cover's arrival on the main thread (the card given it, its colour, `Covers.bound`,
a redraw): 0.03 ms p99; the frames as a screen of covers comes in: 0.14 ms p99.

**Covers asked for nearest first, and not for cards left behind.** Art decodes on one worker in the order it is asked.
`showing()` asked in index order, so a focus in the middle of a long row (a process started again on its saved place,
R2's pages, a held key let go) waited for two screens of covers to its left before its own; and a held key queued a
decode for every card it passed, which the covers on the screen then waited behind. Now the focused card's cover is
asked for first, then outward (`Covers.order`), and Art's worker asks, just before it decodes, whether the card is
still in the window the view last reported (`Covers.Near`, volatile; `Art.cover`'s `stillNear`); one that isn't is not
decoded and asks again when it is near again. Art's worker modelled behind the real view (`TopCovers`):

| A decode takes | Start mid-row: screen covered | Right held 3 s, let go: screen covered after | Decodes for cards left behind |
|---|---|---|---|
| 8 ms | 183 -> 67 ms | 0 -> 0 ms | 0 -> 0 |
| 16 ms | 367 -> 142 ms | 292 -> 292 ms | 0 -> 0 |
| 32 ms (a big JPEG on a little core) | 733 -> 283 ms | 2658 -> 708 ms | 99 -> 0 (61 skipped) |

**Cold start.** The view's share of a cold start (made, 5000 games given, laid out, its first frame): 0.34 ms. Home's
`fill()` gives every game a tile with its play facts in words on the main thread (at start once the library is read,
and at each change): 5000 plural lookups and 5000 `NumberFormat`s. Now each value is said once (`Played.Memo`: most of
a library says "Not played yet" or a few hours): 81 lookups, 3.2 -> 0.4 ms on the host's stand-in (Android's lookups
cost more; the count is what carries over). Without favourites or hidden games no key string is made per game.
`setData` scales linearly: 0.03, 0.03, 0.06, 0.15 ms for 1000, 2000, 5000, 10000 games; about 515 bytes a game held.

**Memory at every trim level** (`Covers.plan`, used by `HomeActivity.trimMemory`; `TopBudget` with 40 covers held,
36.6 MB): RUNNING_MODERATE, LOW, CRITICAL (not sent since Android 14; Home is in front): nothing let go. UI_HIDDEN (a
game in front): Art's cache and every cover off the screen, 36.6 -> 5.5 MB, the six on the screen kept. BACKGROUND,
MODERATE, COMPLETE: every cover and the backdrop, 36.6 -> 0 MB. At every level the next frame draws the focused card,
nothing is asked for again until Home is shown (`onStart`: `reportAgain`).

**Wakes** (the top screen's process, counted): Home in front and idle: the clock's `TIME_TICK` once a minute and
screen care's step. Care stepped on its own timer from the last input, up to 59 s from the clock's tick: an idle hour
woke 118 times; the step now waits for the clock's next whole minute (`Care.onMinute`), so the two share a wake: 59
(`CareTest`). The dim comes between 2 and 3 minutes idle, still before the screen goes off. A game in front or the
screen off (Home stopped): no receiver, no posted runnable, no timer (`LifecycleTest`, `TopLean`). Documented
exceptions: the empty library's rescan every 5 s (only in front with no games), the boot animation poll (every
50 ms for at most 8 s at boot), and `Hwd`'s reconnect every 10 s on an image without `hypnos-hwd` (never on HypnOS).

**On a Thor** (not measured here):
- Frames: `adb shell dumpsys gfxinfo org.hypnos.launcher reset`, scroll a 5000-game row with a held stick, page with
  R2, open and close a game page, then `adb shell dumpsys gfxinfo org.hypnos.launcher framestats` (janky frames, 50th
  to 99th percentiles; the frame deadline is 8.33 ms on the top panel).
- A trace: `adb shell perfetto -o /data/misc/perfetto-traces/home.pftrace -t 20s -a org.hypnos.launcher sched freq
  gfx view input am wm dalvik`, then `adb pull /data/misc/perfetto-traces/home.pftrace` (UI thread and RenderThread
  slices, the `hypnos-art` worker's decodes against the focus moves).
- Cold start: `adb shell am force-stop org.hypnos.launcher; adb shell am start -W -n
  org.hypnos.launcher/.HomeActivity` (TotalTime), and logcat's `Home made in N ms on the main thread`.
- Memory: `adb shell dumpsys meminfo org.hypnos.launcher` before and after each
  `adb shell am send-trim-memory org.hypnos.launcher HIDDEN` (then `BACKGROUND`, `MODERATE`, `COMPLETE`).
- Wakes with the screen off or a game in front: a `perfetto -t 600s sched` trace, the launcher's threads' wakeups
  counted; `adb shell dumpsys alarm | grep -A3 hypnos` (none expected).

### Top screen: sort and filter, collections, backup, resume

Four things players asked for, each a menu of the one sheet (`TopView.setSheet`: a heading, the line under it, a
note, rows with radio buttons, check boxes or switches), given by `HomeMenus` (Android) from plain models a PC
checks (`Shelf`, `Shelves`, `BackupFormat`: `tests/java/ShelfTest`, `BackupTest`). A on a row does what it says and
the sheet shows what changed; B goes up a level (the options, then closed); a change of menu crossfades the words
(the old fade out, then the new in, on the effects spring; never both, never a single-frame cut) while the panel's
height glides to the new rows. TalkBack reads the heading, the line and the note with the sheet, the orders as radio
buttons, Favourites only as a switch, a game's collections as check boxes (`TopShelves`).

- **Sort and filter** (L3 on a shelf, Ctrl+S, or the options' "Sort and filter"): by name, recently played, most
  played, recently added, and by system on a shelf of several systems (Jump back in, Favourites, Recently added, a
  collection); Favourites only (a shelf with no favourite shows them all and the sheet says why: never an empty shelf
  the sheet can't be reached from); on a mixed shelf "Show:" steps through its systems and back to all. Each shelf keeps
  its own choice across reboots (`shelf.<tab id>` in the preferences, removed when it is the shelf's default: Jump back
  in by time, Recently added by date, Favourites by system, a system A to Z). Up and down jump a letter only where the
  shelf is by name. The foot says "L3 Sort" where it has room after every other hint (never taking a word from one).
- **Collections**: the player's own shelves, tabs after Jump back in, Favourites and Recently added (an empty one is in
  the options only). On a game's page the Collections pill (its shelf glyph, the pill an icon chip first when the
  pills are short of room) opens the collections over the page as check boxes, A ticks or unticks, "New collection"
  makes one with the game in it. The options' Collections: each one's Rename (the system's text window: the screen
  keyboard, a pad's or a real one; 40 characters), Move earlier, Move later, Delete (asked first: "Its games stay in
  your library"). Stored as JSON in one preference (`collections`, at most 64 of 5000 games; damaged JSON reads as
  none, never a crash). A collection's tab has its own glyph (`Systems.COLLECTION`).
- **Backup and restore** (the options, or HypnOS settings' rows through `HubBridge`): Back up now writes `HypnOS-backup.json` (backup.md: Home's favourites, play
  times, collections, hidden games, sort choices, settings; the Thor menu's area through its provider) to the games
  folder, else Download, and says where; Restore and add (merge) or Restore and replace, each asked first with the
  backup's date. A newer HypnOS's file is refused calmly ("Update HypnOS, then restore this backup. Nothing was
  changed."), a damaged one too. After a restore the library is read again, the tabs, the open sheet, screen care and
  the bottom screen follow (`HomeActivity.restored`). A press while one is on its way does nothing; HypnOS settings'
  call waits its turn behind it (20 s at most, then 10 s for its own, the Thor menu's area 4 s of them). In
  safe mode Back up now stays (it is what safe mode is for); restore and other apps' areas are off.
- **Resume** (R3 anywhere on Home, Ctrl+R): with a game running, back to it; else the game played last starts from
  wherever the player is: the sheet and the page close, Jump back in comes in with that game focused (wherever the
  shelf's order put it: `Row.resume`), and it starts there with its loading indicator. "R3 Last game" in the foot on
  any other tab, where there is room.

Safe mode turns off the extras that could be what crashed: no sorting or filtering (each shelf in its own order), no
collections' tabs, no Collections pill, no L3 sheet (`FailSoftTest`'s source checks).

**Presses per everyday task** (pad; before: without these menus, after: with them):

| Task | Before | After |
|---|---|---|
| Start the game played last from a system's shelf 4 tabs on | L1 x4, A: 5 (more from a game's page: B first) | R3: 1 |
| Back to the game running, from anywhere on Home | Home: 1 | R3 or Home: 1 |
| Sort a system's shelf by most played | not possible | L3, Down x2, A: 4 |
| Only the favourites of a system's shelf | not possible (Favourites mixes every system) | L3, Down x4, A: 6 |
| Only one system's games on Favourites | not possible | L3, Down x5, A (A again for the next system): 7 |
| Put a game into a new collection | not possible | X, Right to Collections (x4 with Performance and Emulator, else x2), A, A: 7 or 5 |
| Open a collection | not possible | R1 x2 or x3 from Jump back in |
| Back up everything HypnOS keeps | not possible on the device (adb) | Start, Down x5, A, A: 8 |
| Restore a backup (add to what is there) | not possible on the device | Start, Down x5, A, Down, A, A: 10 |

Keyboard: Ctrl+S is L3, Ctrl+R is R3 (the foot names the keys after a keyboard's key); the sheet's rows take Enter,
Esc, the arrows, Home and End as every sheet does. Mouse and touch: the options' rows and the page's pills by click or
tap; a sheet row's tap is A on it.

Checks: `ShelfTest` ( the choice's preference read back whatever it holds, each
order and filter, favourites only on a shelf with none, collections made, renamed, moved, deleted, merged from a
backup and their sorts moved with them, read from damaged JSON, play times put back by merge and replace),
`TopShelves` (the keys, B up a level, the sheet after a process death,
R3 from the dock, over the page and over the sheet, R3 with a game running, Ctrl+S and Ctrl+R, the Collections pill
and its absence in safe mode, the foot's L3 and R3 only with room, TalkBack's roles, the crossfade; 11 states in 15
locales at font scales 1, 1.3 and 2 in both palettes: no word over another, off the screen or cut outside the
sheet's rows; the marks' contrast; 0 bytes a frame while menus change, under `-Xint`, with a control),
`FailSoftTest` (the safe-mode gates), `Preview` (the foot's R3, the page's pills).
Renders: `PREVIEW_SHELVES=<dir> sh tests/preview.sh` (`shelves-<state>-<lang>-<palette>.png`, `before-after-sheet.png`).

### Top screen: what the checks guard against

The features' interactions found by reading the top screen again as a reviewer, each fixed with a host check that
fails on the code before the fix:

- **Screen care with TalkBack and the mouse.** The bar and the foot move a few px on screen care's orbit, but their
  nodes (the tabs, the status, the hints) stayed where they were laid out: TalkBack's ring, the mouse's hover layer and
  their hit boxes were up to 4 px off what they ring. `nodeBounds` now moves them with the drawing (`TopInput`).
- **The foot's Page hint.** `hintsWanted` admitted "L2 R2 Page" with 16 dp more room than `fitFoot` then gave the foot;
  where it fit only bare (a failed start's "Set up", a long row's "Play"), the right's buttons lost their words to keep
  an optional hint. Both use the same room now: Page shows only where everything fits with its words (`TopStress`).
- **Held keyboard keys.** Android repeats a held key; the pad's buttons acted once, a keyboard's Enter, Esc and menu
  key did not: a held Enter pressed a game page's pill (Performance cycling) or an option again and again, a held
  menu key opened and shut the options sheet. `Input.once` names the keys that act once (`InputTest`).
- **The state kept across a process death** was told by the wall clock less the uptime, which moves when the network
  sets the clock after the boot; it is the system's boot count now (`Settings.Global.BOOT_COUNT`, `LifecycleTest`).
- **A backdrop's screenshot** was decoded by Art's own code, whatever its header claimed (a "60000 x 60000" file read
  whole on the art worker, the covers waiting behind it). `Decode.backdrop` refuses what `Decode.cover` refuses
  (`Pictures`).
- **The Performance pill** went for the launcher's whole life (until a reboot) after one PROFILE request `hypnos-hwd`
  did not answer; now for `GamePage.HWD_RETRY_MS` (a minute).
- **Letters measured each frame.** The bar's avatar letter and a coverless game's letter went into the text stack in
  every frame drawn; the width table answers now (`TopLean`).
- **TopA11y's allocation check** (TalkBack's ring) once counted 360 bytes over 400 frames on a loaded machine. Not
  onDraw: run under the interpreter it counts 0 every time, and a trace of every allocation in the frame shows only the
  host's Java2D stand-ins. With the JIT, a compiled method deoptimizing mid-frame makes its scalar-replaced objects
  again on the heap. The check runs on its own under `-Xint` now, as `Preview alloc` does, with a control that must
  count (`TopA11y alloc`).
- **The sheet after a process death** came back as the options whatever it was (L3's sort sheet too), on the row
  number the other menu had: another option chosen. It comes back as what it opened for, its row only where the menu
  is the same (`TopShelves` death).
- **A merged restore's collection sorts.** A merge gives a backup's collection another id where its id is taken (its
  c2 is c3 here); its sort and filter was restored under the old id, onto this device's own c2. The sorts follow their
  collections now (`Shelves.prefs`, `ShelfTest`).
- **HypnOS settings' Back up and Restore** (`HubBridge`) were answered "didn't work" while one of Home's own was on its
  way, and in a process started for the call ran before the storage was picked (the file to Download). They wait
  their turn now (`BackupTest` with the sources).
- **What a restore changed** shows the same from either side (`HomeActivity.restored`): the open options' rows (Show
  hidden games, the switches) and screen care stayed as before a restore from HypnOS settings (`BackupTest`).
- Cleanups: `Core.bottomDisplay` goes through `Screens.bottom` (the checked rule, not a second copy); forwarders and
  wrappers nothing needed went (HomeActivity's `emulatorOf`, `played(Context)`, `mainOptions`, Art's `decode`,
  `Shelves.byTab` and `holding`); the stick lights' colour is formatted in `Locale.ROOT`.
- **Product.** HypnosLauncher and ThorMenu are compiled ahead of time with `speed` from one list (perf.mk's
  `HYPNOS_PERF_SPEED_APPS`; launcher.mk's second entry went), and `check-product.sh` fails a product that installs
  either without it.
- Films (`TopFilm`): `care` (the orbit's steps, the dim, a key that only wakes; the idle minutes are a time skip),
  `input` (the same moves by pad, keyboard and mouse, the pointer drawn, the foot's hints switching) and `tour`, which
  `-Dfilm.lang=ar -Dfilm.scale=1.3` and `-Dfilm.hc=1` record right to left at a larger font and with high contrast.

### Top screen: not checked on a Thor

What the host can't show, in one list (each section's checks are on a PC):

- TalkBack and Switch Access on the device; the reflection for high contrast text; a locale change while running.
- The fonts (the host's are stand-ins for Noto CJK and Noto Naskh: widths differ slightly), and whether each
  translation reads naturally (the native speakers' review).
- A real process death (`adb shell am kill` with Home in the background), whether the system gives a `stateNotNeeded`
  Home its Bundle (the preferences cover it either way), and the Thor's bottom panel switch as `Display.STATE_OFF`.
- A real keyboard's and mouse's events through `ViewRootImpl` (the synthetic D-pad keys from a stick,
  `onResolvePointerIcon`, a trackpad's scroll as `SOURCE_MOUSE`), the key layouts of real Xbox, PlayStation and Switch
  pads (which key the Guide/PS button is), Ctrl+Tab and Alt+Tab against the system's own shortcuts; L3 and R3 on the
  Thor's sticks.
- Whether screen care's 4 px a minute is enough for these panels (AYN publishes no burn-in data), the dim on the real
  panel, and that a held stick's synthetic keys count as activity for the system's own timeout.
- The frames, cold start, memory and wakes on the device (the commands under the frame budget above).
- The rename window and its keyboard; writing the backup to the card and to Download under scoped storage; the
  provider calls between the launcher and the Thor menu (HypnOS settings' Back up and Restore, the Thor menu's area),
  their timings with a slow `hypnos-hwd`, and a restore's effect on a running Thor menu.

### Bottom screen (BottomActivity, `BottomView`)

- A status row with the HypnOS mark, the time, Wi-Fi and the battery; under it two tab pills with glyphs, Apps and
  Running (with a badge for how many), between L1 and R1 badges. The selected tab is filled.
- Apps: a search pill on top (Y, or a tap, opens the keyboard) and an alphabetical grid of round icons, five per row,
  labels on up to two lines. The focused icon morphs into the 9-sided cookie on a plate, with the ring and glow.
  L2 and R2 move the focus a screenful (the rows the screen holds, two on the Thor) down or up the grid, in the
  same column, stopping at the ends; the foot says "L2 R2 Page" when the grid is longer than the screen (round 7:
  always, the foot makes room for it; see the foot below).
- Touch: a drag moves the grid (or the Running cards) with the finger, past an end only with resistance; let go,
  it goes on at the finger's speed on a critically damped spring to where that speed carries it, stopping at the
  ends without passing them. The ring hides until a key.
- The search is one search for the whole device: "Search games and apps". A query shows the games it matches
  first (at most ten, `BottomView.GAMES_MAX`, as small covers with rounded corners, or their system's plate),
  then the apps; the hidden games are left out. A (or a tap) on a game starts it on the top screen (its loading
  and any error are shown there); the foot says A Play. Only the covers of the games a search shows are decoded.
- Running: the newest task as one large card, "NOW PLAYING" when it is the game started from the launcher (then
  with the game's name, its system's badge and its play time), "LAST OPENED" for anything else: its snapshot
  under a scrim, the title, and a filled "A Resume" pill. Under it "Also running": the other tasks as small cards
  with their snapshot, label and a close X, and a "Close all" pill beside the header. A brings a task back on the
  display it was on; X closes the focused one; START closes all. The list is polled while the tab is visible: 3 s
  after a change or an input, then 6, 12, 24 and 30 s while it comes back the same, and not at all 5 minutes after
  the last input (`TaskRules.pollDelay`: an idle hour wakes 13 times, not 1200; the next key, touch, resume or the
  tab opened polls again). Round 4: while the system tells the launcher of task changes (`TaskWatch`, an
  `ITaskStackListener` registered by reflection with `MANAGE_ACTIVITY_TASKS`; a burst of calls read once, 300 ms
  after the last) the list is read when told and never polled, the first 5 idle minutes included (0 wakes; checked
  in `SwitcherRulesTest`); where registering fails, the poll above stays. With nothing running, a glyph and two lines say so. A card closed (X, its close button, or gone
  by the next poll) shrinks and fades where it was while the cards after it slide into its place; a task new to
  the list fades and grows in.
- The foot names the buttons: A Open, X Pin to dock, START Options on an app (A Play, START Options on a game the
  search found; Y Search where the focus is on no item: the pill's own Y disc says it over the grid), L2 R2
  Page where the grid is longer than the screen; A Resume, X Close, START Close all on Running; SELECT Games at
  the right; a button is never named twice (on the search pill only A Search, on Close all only A Close all).
  L1/R1 switch the tabs (the focus goes into the tab); left and right on the tabs switch them and stay there.
- Round 7, the foot fits every hint it names: with real Roboto, "L2 R2 Page" had been 26 px short of the Apps foot
  since START Options replaced Y Search, and was dropped. The hints now flow onto a second line where one is not
  enough (greedy, SELECT Games at the end of the last line, 16 dp between hints), and the foot grows to hold it
  (`BottomView.fitMode`, `footFor`): on Apps the grid gives the room; on Running the large card and the small
  cards' pictures give it, down to a floor (`NOW_MIN`, `THUMB_MIN`), then the hints' words are drawn smaller, never
  below the system's font scale. A keyboard's names (Enter, Esc, Shift+F10...) first try the pad's foot height,
  their words down to 0.85x, so nothing moves when the player switches from the pad to the keyboard. The foot's
  height is worked out once per tab and input for the screen, the language and the font scale (`footFit`; on a
  new size, configuration or language) and changes on a spring between tabs. `FootFit` (preview.sh) checks 15
  locales (English, its 12 translations, en-XA and ar-XB) at font scales 1, 1.15, 1.3, 1.5, 1.75 and 2, pad and
  keyboard, on an app, a found game, the search pill, a Running card and the options sheet, with 400 apps: every
  hint that place names is drawn whole, on the screen, over nothing else, in at most two lines (2705 checks; 332
  failed before). `FootFit render <dir>` writes renders of the foot.
- The system's font scale (0.85 to 2.0) is honoured: the words grow and the rows, tabs, pills and cards that hold
  them grow with them (`g = clamp(fontScale - 1, 0, 1)`); the large card's name grows less (at most 1.35x, as
  Android scales large type). Long names, searches and facts are cut to their room with an ellipsis, a word wider
  than its cell is ellipsized, never broken mid-word, and no cut falls inside a surrogate pair, an emoji's ZWJ
  sequence or a combining mark (`Draw.whole`). Checked by `Robust` (below).
- Accessibility: `BottomView` is an `AccessibilityNodeProvider` (`Nodes`, shared with the top screen): the tabs (a
  tab strip; Running says how many run), the status in words, the search field, the grid (a collection of all its
  rows and columns; scroll forward and back a page) and its items in view (a click opens an app or plays a found
  game; a long click opens its options, the Pin action pins an app), the large card and the "Also running" row of small cards (click
  resumes, dismiss or the Close action closes), Close all, and the foot's words. Bounds follow the scroll as drawn
  and are at least 48 dp (the tabs' touch area is 48 dp too); items cut under 48 dp by the grid's edges are not
  shown. The pad's focus and TalkBack's move together; where TalkBack's focus is on something the pad cannot reach
  (the status, the foot), the view draws a ring of its own there. The pane title is the tab's name. Remove
  animations snaps every spring (`Spring.durationScale` 0).
- Memory: the drawer holds icons only for the grid's window and half a window either side (`appsShown`; 49 icons at
  most for 300 apps, 3.1 MB, were all 300, 18 MB); `Apps`' icon cache is bounded at 4 MB as well as 160 entries;
  a found game's cover is decoded at its card's size (48 x 64 dp at the focus's growth, not 88 dp square) and
  `Art.fill` scales a cover the power-of-two sampling left over 1.5x too large; a Running card's picture is as
  wide as its card (the large card's 1167 px, a small card's 348 px; all were 640 px). At `onTrimMemory`
  (`UI_HIDDEN` and past it) the drawer's icons, the Running pictures and the found covers are let go; the grid's
  window asks again as it is drawn, the tab on resume. The app list (`Apps.list`, a binder call per profile and a
  sort) is made off the main thread. A status broadcast with nothing changed draws nothing.
  Round 7, every trim level (`BottomView.trim`): `RUNNING_MODERATE` lets go of the pictures of the tab not shown,
  `RUNNING_LOW` and `_CRITICAL` also of every picture out of view (the grid's rows on the screen are kept) and of
  `Apps`' icon cache, `UI_HIDDEN` and past it of all of them (the icon cache too from `BACKGROUND` on; a screen
  merely hidden keeps it so the drawer comes back quickly). Nothing is made again until it is drawn. `BottomPerf
  memory` checks each level on both tabs with 400 apps, 5000 games and 12 tasks: the bytes before and after (Apps
  shown, `RUNNING_MODERATE` 7.1 to 3.1 MB, `RUNNING_LOW` 7.1 to 1.3 MB; Running shown 6.4 to 4.1 MB; 0 from
  `UI_HIDDEN`; before, nothing below `UI_HIDDEN`) and that the next frame draws, the pictures asked for again.
- Round 7, cold start: the library's games (only the search uses them) are listed after the first frame
  (`view.post`), at once only when a search kept from before a process death needs them; `AutoLaunch.offer` reads
  its choice, the boot count, safe mode and first run's state on a thread of its own. `BottomPerf cold` (seven fresh
  JVMs each): first frame 454.9 ms before, 408.7 ms now on the host, 5.3 to 3.7 MB allocated before it.
- Round 8, the search lowers each title once, when the lists arrive (`BottomView.setApps`, `setGames`: `appKeys`,
  `gameKeys`, in `Locale.ROOT`), not each title at each typed letter; `Preview checks` types "game num" letter by
  letter over 2000 games and counts no title lowered again (`keysMade`).
- Round 8, the options sheet fits the screen at every font scale: with too many rows for the room above the foot
  its paddings and row heights tighten (`sheetSq`, in tenths, worked out with the rows) down to the text's own height.
  At font scale 2 it used to rise 46 px past the top of the screen; `Robust` opens it in English and en-XA at 0.85 to
  2 and finds its top on the screen and its bottom above the foot.
- Round 8, the pictures a remade view asks for (a density or font change: `BottomActivity.remake`) are told to the
  view in front, not the one let go (`redraw`); `Registrations` refuses a method reference to `view` in a file
  that makes it again.
- Round 7, `TaskWatch` is listened to only while the Running tab is looked at (`TaskWatch.want`,
  `TaskRules.wakes`): with a game in front, the system's task calls are dropped on the binder thread, and the main
  thread wakes 0 times in an hour of play (87 calls), not 149 (`SwitcherRulesTest`). The Running tab reads the list
  as it opens.
- On a TV (display aspect above 1.5) BottomActivity shows the top screen's layout instead, with the same options
  sheet (START) and avatar, and the pad's Home pressed again there takes the player back to the game, as on the
  top screen (`BottomActivity.onNewIntent`). Round 4: its covers, let go at `onTrimMemory`, are asked for again when
  the screen is shown again (`onStart`: `TopView.reportAgain`), not only when the focus moves.
- Round 4, the grid's rows have the room for a two-line label at every font scale: a row is the icon, two lines of
  the label, their descent, a gap and the focused cell's plate above the next icon (`CELL_H`); "Dual Screen
  Player" at 1.3 no longer runs into the focused cell below (`Robust`: the second line inside its own plate and
  above the plate of the cell under it, at 0.85 to 2.0).
- Pictures from files (covers, scraped art) are decoded through `Decode`: the bounds read first, a file over 64
  megapixels or more than 8:1 refused, the rest sampled to the size drawn; a file that fails is remembered by its
  name, length and time and not decoded again until it changes or memory is trimmed. `Pictures` (preview.sh) feeds
  real files: empty, noise, text, a PNG cut in its header and half way, a 60000 x 60000 header, 4000 x 4000 PNG and
  JPEG, 20:1 strips; each is drawn or refused without a crash and at its drawn size (16 checks).

#### Words, languages, right to left and High contrast text (round 4)

- Every word the bottom screen, the tray and the first run show or say is a string resource (`strings_bottom.xml`,
  45; `strings_firstrun.xml`, 52; the shared `strings.xml`), read when the view is made and again on a configuration
  change (`words()`), never per frame. Numbers and percentages are the locale's (`Lang.number`, `Lang.percent`),
  names put into a sentence are isolated (`Lang.isolate`). `tests/run.sh` fails on a literal a person would see in
  `BottomView`, `BottomActivity`, `Apps`, `Tray`, `Switcher`, `TaskWatch`, `Decode`, `GestureView`, `Gestures`,
  `EdgeGesture` and the first run's three files (`Literals`).
- Right to left (Arabic, Hebrew, Persian, Urdu, ar-XB, Force RTL layout direction) the views draw their layout
  mirrored about the middle (`Draw.mirror`): the tabs, the grid's rows, the cards and the hint bar run right to
  left, text is start-aligned on the right, chevrons and switches mirror. Words and pictures are flipped back about
  their own middle and read the right way round; so are the things that do not mirror: the HypnOS mark, the
  battery, the magnifier, a tick, the systems' glyphs (`Draw.straight`). TalkBack's boxes and touches follow. The
  pad's sides keep their place on the screen: left and L1 go to what is drawn on the left, and the names drawn for
  L1 and R1 are swapped to match. Only the tray mirrors in `GestureView`; the carried card follows the finger.
- `Locales` (preview.sh) draws every state in en-XA and ar-XB at font scale 1 and 1.3 and checks their words (none
  over another, off the screen, cut); with the en words right to left, each of 48 frames is the left-to-right one
  reflected item by item within 1 px (1524 items, 576 TalkBack boxes; pictures and names the right way round), the
  shoulder keys' names the only allowed difference. A control (a frame against itself) fails it.
- High contrast text (Settings, Accessibility): read with the words and when the window has the focus again
  (`Lang.highTextContrast`), every word is drawn pure white or black, as its colour is light or dark, over an
  outline of the other (`Draw.say`). `HighText` (preview.sh) checks 600 words in both palettes at font scale 1 and
  1.3: all pure and outlined, 7:1 or more from the surface around them (the lowest 8.1:1).

#### Languages and the lifecycle (round 5)

- **Languages.** `strings_bottom.xml` (45) and `strings_firstrun.xml` (52) are in de, es, fr, it, pt-rBR, ru, pl, tr,
  ja, ko, zh-rCN and ar (`res/values-<lang>/`, 97 strings each, 1164 in all). They are **machine-made and need a
  native speaker's review before a release**; each file says so at its head. Platform words as Android's Settings
  say them (WLAN in German and Chinese, Wi-Fi elsewhere; the dock as the top screen's files name it); product,
  system, folder (`roms`) and button names are not translated. There are no plurals in these files (the dock's
  count is fixed at 6, said with a colon or a "most" where a language would need a plural). `Translations`
  (run.sh) checks them with their own allowlist, `tests/translations-allowed-bottom.txt` (GMT, Wi-Fi, GB/MB, TV,
  Italian "Password"): every string there, the same placeholders, nothing left word for word English.
- `Locales languages` (preview.sh) draws every bottom state and the tray (10) in the 12 languages at font scale 1
  and 1.3 (240 frames) with the host's fonts for CJK, Arabic and Cyrillic (tests only): Robust's word checks, none
  of the screen's words left in English (a control: the en screen read as Japanese is seen) or cut short with an
  ellipsis, Arabic's 108 pictures where Force RTL puts them. `PREVIEW_LANGUAGES=<dir>` writes a contact sheet per
  language. Three first-run titles and five rows were shortened where the check found them cut at 1.3 (the
  translator comments now give the real room: titles ~16 characters, rows ~30).
- **The shoulder keys right to left.** The names drawn beside the tabs stay the keys' names: Android never renames
  or mirrors a pad's keys by language (KeyEvent's codes and the Thor's printed L1 and R1 are the same in every
  locale), so with the layout mirrored the name drawn on the left is still L1 and L1 brings the tab drawn there
  (Running, in Arabic). `Locales languages` checks it in de and ar.
- **Process death.** BottomActivity no longer has `stateNotNeeded`: `BottomView.save` puts the tab, the focus (by
  title and subtitle, found again when the lists come back), both scrolls, a small card's focus and the search
  (its words and whether the field was open) in a small Bundle; `restore` takes them back once the lists arrive.
  `Lifecycle` (preview.sh) saves 7 states, makes a fresh view from the Bundle alone and compares the frames to the
  pixel, the running order shuffled, a Bundle saved before the lists, a gone item, and a control.
- **Configuration changes in place** (manifest `configChanges`: locale, layout direction, ui mode, density, ...):
  the words, direction, night mode and High contrast text are read again in the same view, which draws as a fresh
  one would (checked for en-XA, de, Force RTL, night mode told twice, High contrast on and off); a new density or
  font scale remakes the view with its state kept (2.5, 1.75; 1.3, 2.0); the blue palette too.
- **Displays.** `Screens` says which screens are usable (absent or off: not); Select is offered (hint, foot and key)
  only while the other screen is there and on, and the tray moves to the screen that is (`Gestures.refresh`).
  BottomActivity listens to the displays while started. `GestureTest` walks 7 display lists (the top screen off, gone,
  back, a TV, ...). `Registrations` (run.sh) counts every receiver, callback, listener and timer registered against
  those let go in the same file (BottomActivity 6/6, FirstRunActivity 5/5, TaskWatch 1/1), with a control.

#### An item's options and Open at startup (round 6)

- **Options.** A long press on an app or a game the search found (the options open while the finger is still down,
  at Android's 400 ms; the lift picks nothing), START or the keyboard's menu key on it, or TalkBack's long click,
  opens its options: a sheet that rises from the foot over a scrim (`BottomView.openSheet`; opacity on the effects
  spring, position on the spatial default, the chosen row's plate gliding on the spatial fast one). An app's rows:
  Open, Pin to dock (Take off dock when it is there), Open at startup, App info (Android's page about the app,
  `LauncherApps.startAppDetailsActivity`, on the top screen). A game's: Play, Open at startup. Up and down move along
  the rows, A (Enter, Space, a tap) picks one, B (Back, Esc, START, the menu key, a tap outside) closes it; the keys
  under it do nothing while it is open; the foot says A Select, B Back. TalkBack sees a list named for the item, its
  rows as buttons and Open at startup as a switch, and can dismiss it. A long press used to pin an app at once: X
  still does, and Pin to dock is the sheet's second row.
- **Open at startup** (parity row `apps.auto_launch`). A switch: on, this app or game opens by itself after each
  restart; only one at a time (switching it on for another replaces the first), none by default. Kept in the
  launcher's preferences (`hypnos`, `autostart`: `app:<package>/<activity>` or `game:<system>/<path>`), so it
  survives reboots and updates. At a boot `AutoLaunch.offer` (from Home's and the bottom screen's `onResume`,
  whichever comes first) asks `AutoRules.decide`: nothing is chosen, safe mode (`PackageManager.isSafeMode`), the
  first run not finished (`FirstRunActivity.pending`), already handled in this boot (`Settings.Global.BOOT_COUNT`,
  kept before the wait, so a launcher restarted in the same boot never opens it again; without a boot count, only
  in the first 3 minutes after the boot) or something started meanwhile: nothing. Otherwise it waits for that
  window's first frame (a frame-commit callback) and for the boot animation's end (`HomeActivity.afterBootAnimation`),
  shows a notice on the top screen ("Opening Mango Kart… Hold B to stay on Home") and opens it 3 s later
  (`AutoRules.GRACE_MS`) on the top screen, as the drawer would (`Games.app`, `Games.launch`; a game waits up to 30 s
  for the library when the card is read late). B, Back or Esc at any moment before (from the boot animation on: the
  launcher's window has the keys under it) keeps Home and says so. A chosen app uninstalled or a game no longer in the
  library: nothing opens, the choice stays (the card may be back). The first run's last page offers the same choice
  as a row (firstrun.md; optional, off by default). If the window's first frame is never reported (the frame-commit
  callback lost: round 8), the wait gives up on it after 10 s (`AutoRules.FRAME_WAIT_MS`, `Countdown.late`) instead
  of waiting, and keeping B, for the life of the process. `AutoTest` (run.sh, 59 checks): the choice's form,
  the switch, every reason not to open, the steps (frame and boot animation in either order, the notice's time, B,
  Back and Esc counting or waiting, each step once) and the Android side read from the sources; `Preview checks`
  (29 checks: START, the menu key, the rows, the switch, B, Esc, a long press held and lifted, a tap outside, a
  game's rows), `BottomA11y` (the sheet's nodes, 48 dp), `Preview alloc` (the sheet: 0 bytes per frame), `Preview
  contrast` (its lines, mid-glide). **Device only:** the boot count, the toast on the top screen, the frame-commit
  callback at a real boot, B held through the boot animation, safe mode.

#### Every kind of input on the bottom screen (round 6)

Built on the shared table `Input.java` (the kind of input in use, a keyboard's keys as the pad's, the triggers, the
wheel). The activity passes each key's kind to `Input.seen` before the view has it; touches, the pointer and the wheel
tell it from the view.

- **A keyboard.** The arrows move the focus as the D-pad does; Tab and Shift+Tab go through the reading order (the
  grid row by row, then the search pill and the tabs before it; on Running the cards, then Close all); Home and End
  the first and the last item; PgUp and PgDn page as L2 and R2; Enter and Space open (A); Esc is B (it closes the
  options and the search field); the menu key opens an item's options (START); Shift+F10 pins as X does and Ctrl+D or
  Ctrl+F open the search (Y), as the shared table has them; Ctrl+Tab and Ctrl+Shift+Tab switch tabs (R1, L1). A
  letter or a digit typed with no field open opens the search with it in the field (Apps first if Running was
  shown); from then on the field has every key it needs (the letters, the arrows inside it, Backspace) and only Esc
  (or B) closes it and Down goes to what it found, the words kept. Nothing is taken with Ctrl, Alt or Meta held
  except Ctrl+Tab, Ctrl+D and Ctrl+F; a controller's button that carries a character is its button, never typing.
- **A mouse or a trackpad.** The thing under the pointer (a tab, the search pill, an app, a running card, Close all,
  a row of the options) gets M3's hover state layer, `onSurface` at 8 %, fading in on the effects fast spring as the
  one it left fades out; it is not the pad's focus, which a click moves no more than a tap does. The pointer is a
  hand (`PointerIcon.TYPE_HAND`) over each of them, Android's own elsewhere. The wheel and two fingers scroll the grid
  or the Running cards on their spatial spring, 64 dp a notch (`BottomView.WHEEL_DP`, Android's scaled scroll
  factor; a trackpad's fractions as much less), and step along the options' rows. The right button opens an item's
  options (Android's secondary click, as a long press), and outside the open options closes them; a left click is a
  tap.
- **Other controllers.** Xbox, PlayStation and Switch-layout controllers arrive as Android's `KEYCODE_BUTTON_*`; the
  left stick and the hat are left to Android, which turns them into D-pad keys with repeat. Analog triggers are L2
  and R2 once past half way (released under 30 %: no flicker), never twice from a controller that sends the
  buttons as keys too (`Input.Trigger`). A controller's Guide or Home button: `KEYCODE_BUTTON_MODE` is the Thor
  button's (`Keys.key` hands it to `ThorButton`); one that sends `KEYCODE_HOME` is Android's Home, which the system
  keeps and which brings Home anyway. HypnOS's A/B swap is the built-in pad's, made in `hypnos-hwd` before Android
  sees the keys (`padmap.c`, `swap_ab`), so the launcher follows it with nothing to do; other controllers keep
  Android's own layout for them.
- **The hints.** They name the keys of what is in use: the pad's glyphs (the pad, touch), a keyboard's keys (Enter
  Open, Shift+F10 Pin to dock, Menu Options, PgUp PgDn Page, F6 Games; a key the keyboard has nothing for is left
  out), or nothing while a mouse is used (its clicks need none: the Android and Steam convention). The next pad press
  brings the glyphs back. A change crossfades the foot on the effects spring (the line before fades out where it was
  while the new one fades in; nothing moves) and fades the pad's glyphs elsewhere (L1 and R1 by the tabs, Y on the
  search pill, A on Resume).
- **Tests.** `BottomInput` (preview.sh, 69 checks) drives real `KeyEvent`s and `MotionEvent`s with their sources:
  an app's options reached by the pad (Right, START), a keyboard (Tab, Menu), a mouse (its right button) and touch
  (a long press) land in the same state, and the same app opened by A, Enter, Space, a click; Tab's reading order,
  Home, End, PgUp, PgDn, Ctrl+F, Ctrl+D, typing (and not with Ctrl or Alt, not from a controller, not under the
  options), Esc; the hints for each kind and the crossfade on and never back with nothing moving; hover, the hand,
  the wheel (one notch 64 dp on its spring, a trackpad's quarter, clamped at the top), the right button; the
  triggers' threshold and the keyed controller. `Preview alloc` gains "BottomView (keyboard, mouse)": 0 bytes per
  frame. **Device only:** a real keyboard's and trackpad's events (Android's scroll factor on the device, a
  trackpad's two-finger right click), a Bluetooth controller's trigger axes and Guide key.

#### Fail soft and the platform's rules (round 9)

When the system says no, the bottom screen says so calmly. It does not crash, and it does not wait forever.

- **Apps.** `Apps.list` never throws. If `LauncherApps` is missing or refuses (a `SecurityException`, a profile
  that is going away), it logs, keeps the last list it had, and waits `Apps.RETRY_MS` (2 s) before asking again.
  `Apps.failed()` tells the activity. The grid then shows "Apps can't be listed" with its line under,
  and tries again after 3 s, 6 s, 12 s and so on up to 60 s (`TaskRules.appsRetry`). A list that comes back empty
  shows "No apps yet" instead of "Loading" forever. These are `BottomView.APPS_LOADING`, `APPS_READY` and
  `APPS_FAILED`.
- **Running.** `getRecentTasks` without `REAL_GET_TASKS` does not throw: it quietly lists only the launcher's own
  tasks. `Switcher.list` therefore checks the permission first. When the permission is missing, or the system throws
  or returns nothing, Running says "Can't see what's open" (`RUN_UNAVAILABLE`) and does not show "Nothing
  running", which would be wrong.
- **Hidden calls.** `Class.forName` on a hidden class can fail with `ExceptionInInitializerError` or
  `NoClassDefFoundError`. Both are `LinkageError`s, so `catch (Exception)` does not catch them. `Switcher`, `Moves`,
  `TaskWatch` and `Gestures` now catch `Exception | LinkageError` and fall back as gestures.md lists.
- **Open at startup.** Its preferences are read with `getAll()`, and a value of the wrong type (a corrupt file, an
  old version) counts as no choice (`AutoRules.choiceOf`, `bootOf`). It does not throw `ClassCastException`. A
  choice is saved with `commit()` off the main thread. When the write fails (for example, a full disk), the screen
  says "Couldn't save: the device storage is full", where `apply()` would have said nothing.
- **Safe mode** (the crash guard above). A tertiary chip, "Safe mode", sits in the status row with its one line,
  and TalkBack reads them first. Open at startup and the first run wait. The chip is drawn from cached cuts, so it
  allocates nothing per frame.
- **Back on Android 16 and later.** With `targetSdk` 36 or higher, predictive back is on: the system calls neither
  `onBackPressed` nor `dispatchKeyEvent(KEYCODE_BACK)`, and back would just close the activity. `BackKey` registers
  an `OnBackInvokedCallback` (API 33+), which replays the key through `dispatchKeyEvent`. The bottom screen and the
  first run keep their own back handling (close the options, the search, step back).
- **The words** (`bottom_apps_none`, `bottom_apps_failed`, `bottom_running_unavailable`, each with `_more`,
  `bottom_gestures_off` and `bottom_not_saved`) are in the 12 languages, and the pseudo-locale, right-to-left and
  high-contrast checks cover them.
- **Tests.**
  - `tests/hidden` (run by `tests/run.sh`) compiles the real `Switcher`, `Moves`, `TaskWatch`, `Apps`, `TaskRules`
    and `BackKey` against stand-in Android classes in three variants of the platform: hidden classes absent,
    present but refusing (`SecurityException`), and broken (`ExceptionInInitializerError`). Every call has to come
    back with its fallback and nothing thrown. On the round 8 code it reported 10 failures.
  - `Robust` adds the states apps-failed, apps-none, running-off and safe, and checks the words drawn in each.
    `BottomA11y`, `Locales` and `HighText` render them too.
  - `Preview alloc` adds "BottomView (safe mode, the lists refused)", at 0 bytes per frame.
  - `SwitcherRulesTest` checks the retry steps, and `AutoTest` checks the corrupt preferences.
- **Bring-up.** `tools/gaming-lineage/bringup/bottom.sh` runs over adb only. It checks the install, the privileged
  flags, the 11 permissions, the bottom display, the window gestures, the task listener, the recent tasks, the
  apps, the hidden calls, safe mode and crashes, one PASS, FAIL or WARN each, and writes one report file
  (`-o file`). Its test (`tests/test-bottom.sh`) runs it over recorded output from a good device and a broken one.
- **Device only.** The predictive-back callback on a real Android 17 build, the spy windows and
  `moveRootTaskToDisplay` (gestures.md), and `files/last-crash.txt`, which only `adb root` can read (the kit
  says so).

#### Notifications, quick settings and the player (round 10)

The status row is now three buttons on the right and a player in the middle:

- **The quick settings** (the Wi-Fi, battery and percentage cluster, on a tonal pill; R3 from anywhere): a sheet over
  the screen (`ShadeView`, `Shade`) with Wi-Fi, Bluetooth, Airplane mode and Auto-rotate (only where the screen
  turns: an accelerometer) as switch tiles, brightness and media volume as sliders (left and right step a sixteenth;
  a drag), then **Quiet while playing** and **Notifications**. In safe mode a **Restart normally** row comes first
  and the notifications are left out.
- **The bell** (L3 from anywhere) with the count on its shoulder (an M3 badge, `9+` past nine, the language's
  digits). It opens the same sheet on its **Notifications** page: newest first, each with its app's icon (or its
  letter), the app, the title, the text and the time (today's a time, another day's a date). A opens it on the top
  screen, where the game is (its own action; the app when it has none), X dismisses it (not the ones the app keeps),
  Y clears all, B goes back. A swipe sideways dismisses it by touch. A notification coming in pulses the bell
  (spatial spring) unless **Quiet while playing** is on and a game is in front.
- **The player** (while something plays, or paused for under 10 minutes: `Shade.playerShown`): its title, the one
  before, play or pause (crossfaded) and the next. It fades in and out (effects); its buttons keep a tape's order
  right to left too, as Android's own media controls.

Pad: up from the tabs reaches the row (the bell first, left and right along it, down back to the tabs; Tab and
Shift+Tab go through it). Touch and a mouse (hover's state layer, the hand pointer) reach each button; TalkBack reads
each as a button that says what it does (the bell with its count, play with the title). The sheet: up and down
between rows (the column under the same place; from a slider the row's first), left and right along a row or a
slider, A, X, Y and B as its foot says; a keyboard's Enter, Delete and Esc; a mouse's wheel scrolls the list; touch
taps, drags a slider, scrolls the list, taps above the sheet to close it. Its plate glides between cells on a
critically damped spatial spring (never past the sheet), the cells' colours follow it on effects springs, and the
sheet's height changes between the pages on a spring. 0 bytes per frame in `onDraw` (the words are cut and the
percentages made when they change).

**Quiet while playing** (on by default, kept: `bottom.quiet`): with a game in front (`Games.running()` and the top
screen's Home not in front) no notification is announced on the bottom screen, and Do Not Disturb (priority only)
is asked for through the listener (`requestInterruptionFilter`). It is given back when the game goes, but only if it
is still the one this asked for: a person's own Do Not Disturb is never changed and never taken off (`Shade.dnd`,
`bottom.dndOurs`; a launcher that ended mid-game gives it back at its next start).

Android's side, each failing soft:

| Class | What | Refused or missing |
|---|---|---|
| `Notices` | the `NotificationListenerService`: the list (read on its own thread, 150 ms after a burst), open, dismiss, clear all, the interruption filter | no access: the bell stays, the list says "Notifications are hidden" with **Allow** (granted in place where `MANAGE_NOTIFICATION_LISTENERS` lets it, else Android's page on the top screen). Safe mode: it reads nothing and unbinds itself |
| `Media` | `MediaSessionManager.getActiveSessions` through the listener's component; the first playing session, its transport controls | no access or a session gone: no player |
| `Quick` | Wi-Fi (`setWifiEnabled`), airplane mode (`ConnectivityManager.setAirplaneMode`), brightness and rotation (`Settings.System`), the media volume (`AudioManager`, no system panel); Bluetooth's state from `Settings.Global` | each refused: Android's page for it opened on the top screen and the bottom screen says "Wi-Fi: opened in Settings on the top screen". Bluetooth on and off in place needs `BLUETOOTH_CONNECT` (runtime) and `BLUETOOTH_PRIVILEGED`, not asked for yet: its page opens |
| `ShadeLink` | joins them to the views (BottomActivity's part), the setting, Do Not Disturb, the backup | |

The backup (docs/gaming-lineage/backup.md) has a `bottom` area: quiet while playing and Open at startup's choice
(`Shade.backedUp`; not this boot's `bottom.dndOurs` or `autostart.boot`).

Presses with the pad, from the first app on the Apps tab (the top screen's game running):

| Task | Before (round 9) | After |
|---|---|---|
| See the notifications | not possible with the pad (Android's shade is pulled down on the top screen by touch) | 1 (L3), or 4 (up 3, A) |
| Open the newest notification | not possible with the pad | 3 (L3, down, A) |
| Dismiss one | not possible with the pad | 3 (L3, down, X) |
| Clear all | not possible with the pad | 2 (L3, Y) |
| Wi-Fi off | 4 or more (the Thor button, to the menu's Wi-Fi row, A, B), the menu over the game | 2 (R3, A), on the bottom screen: the game untouched |
| Volume a step up | 1 (the volume key) | 1 (the volume key, unchanged), or 4 (R3, down, down, right) |
| Quiet while playing on or off | not possible (Do Not Disturb by touch in Android's shade) | 5 (R3, down 3, A) |
| Pause the music | not possible with the pad (the player's notification, by touch) | 6 (up 3, left 2, A); 1 more for each press after |

(The counts after are the pad paths `StatusPreview` and `ShadePreview` walk. The Thor menu's per-game profiles may
ask for Do Not Disturb too (thormenu.md): each gives back only its own. How the two meet on a device is not checked.)

Tests: `ShadeTest` (the model: the list's order, summaries, the count, Do Not Disturb never touching a person's own,
the rows and moves, a slider's steps, the player's keep, the backup's keys), `ShadePreview` (pad, keyboard, mouse,
touch and TalkBack through both pages; the plate inside the sheet in every frame; the height on a spring; the words
in 15 languages and pseudo-locales at font scales 1 to 2; 0 bytes a frame with a control; contrast 4.5:1 in both
palettes), `StatusPreview` (the row: up from the tabs, a tap, a hover, TalkBack, L3 and R3, the player going with the
focus handed to the bell, right to left, safe mode; the words; 0 bytes a frame with a control), `HiddenApiTest`'s
sources (every call into the notification service caught, safe mode off, refusals said), `LifecycleTest` (the
listener and the sessions' listener paired), the bring-up kit's permission list.

**Device only**: the listener's binding with `config_defaultListenerAccessPackages`, a PendingIntent started on the
top screen from the bottom (the background start lent on 14+), `setAirplaneMode` and `setWifiEnabled` from the
platform-signed launcher, `WRITE_SETTINGS` granted by the platform key, Do Not Disturb from a listener while a
game plays, the media sessions handed to the listener's component, and how the sheet feels at arm's length.

## Visual design

The rules the two views follow. The values are in `Tokens.java`; the drawing is in `Draw.java`.

- Grid: everything sits on 8dp, with 4dp steps inside a component. Side margins are 48dp on the top screen and 24dp
  on the bottom one. Cards in a row are 16dp apart.
- Type ramp (the system font; medium weight where marked): display large 57sp medium for the hero's name (display
  medium 45sp, then display small 36sp when it is too long, then two lines of the headline size); headline small
  24sp medium for the bottom screen's large card; title large 22sp for sheets and empty states; title medium 16sp
  medium for the system's name, the action and the clock; label large 14sp for tabs, chips, hints and names under
  icons; label medium 12sp medium for badges and button names.
- Titles are never cut in the middle of the screen's main line: names on tiles without art and under icons break between words
  onto two lines and only the second line may end in an ellipsis; the hero shows the whole name.
- Color: only the Material 3 roles from the system's dynamic palette. Text is on-surface or on-surface-variant on a
  surface level, or the "on" role of the container it is on. Every pair the views draw is 4.5:1 or more; the
  preview's `contrast` mode checks them in two palettes.
- The scene (top screen): the surface, tinted with `HERO_TINT` of the focused picture's average color (a bright
  picture gets less), then the picture over the whole screen at `SCENE_ALPHA` (55%; a cover standing in for a
  missing screenshot at `SCENE_SOFT_ALPHA`, 40%), then three scrims in the surface color: from the left
  (`SCENE_SCRIM` 84% held over the first 36% of the width, falling to nothing at 86%), from the top (72%, behind
  the bar) and from the foot (88%, behind the row's base and the hints). Text is drawn only where the scrims
  leave it 4.5:1 or more over an all-white picture; `contrast` checks the hero's words, the chips, the bar and the
  foot against that worst case. The tint is worked out once when the focus moves. Nothing reads a bitmap while
  drawing, and there is no blur.
- The screenshot is asked for 140 ms after the focus stops (`BACKDROP_DELAY_MS`; scrolling through a row decodes
  nothing), decoded on the art thread to at most the view's width by 270dp, and crossfaded by an effects spring.
  Off with the preference `backdrop` = false (the options sheet's switch), or `backdrop = off` in the card's
  `settings.conf`; the cover then stands in.
- Tiles that are not focused are dimmed by `TILE_DIM` (30% of the surface over them), so the focused one is the
  brightest thing in the row.
- Focus, visible without color: the focused tile is 1.64 times its neighbours (184dp against 112dp), with a 3dp
  primary ring, a 3dp gap, a glow, corners going from 16dp to 24dp, and the hero and the scene changing to it. On
  the bottom screen's grid a plate also sits behind the focused cell, and the Running cards take the same ring.
- Covers: box art comes in every proportion. A row's tiles take the proportion of its covers (between 0.72 and 1 wide for 1 tall; square in a tab that mixes
  systems). A cover within 15% of its tile's shape is cropped to it; any other is shown whole, centered, on a dark
  tone of its own color.
- Placeholders: a tile without a picture is a plate in a tonal container (primary, secondary or tertiary; a game's
  follows its system, so a row without covers is one color) with its system's glyph on a disc a tone lighter and
  the game's name under it on up to two lines.
- Scrims and edges: white text on a picture sits on a black gradient that reaches 80% at the foot. Content that
  scrolls under something fades into the background with a gradient instead of ending at a hard edge.
- Motion: spatial springs for position, size and corners; effects springs (no overshoot) for color and opacity.

## Motion

One philosophy for everything in the OS that moves (the boot animation, `android/homeboot/bootanimation`, is the
reference): Android 17's Material 3 Expressive motion as Compose Material 3 implements it.

- **Springs only.** Everything that moves is a spring {damping ratio, stiffness} (`Spring.java`), never a duration
  and a curve. Tokens (`Tokens.java`): spatial fast {0.6, 800}, default {0.8, 380}, slow {0.8, 200} for position,
  size, scale, corners and shape, which may overshoot a little; standard spatial {0.9, 1400 / 700 / 300} for calmer
  movement (content rising into place); effects {1.0, 3800 / 1600 / 800} for opacity and color, which never
  overshoot. Text and content fade (effects) and rise (standard spatial); they never hop or bounce. Groups of things
  that each need their own spring released at a different time (a row's tiles at the entrance, the loading
  indicator's morphs) use the closed form of the same spring (`Spring.at`): no object per item.
- **Shape morphing** (`Shapes.java`): Material 3's shapes as outline radii r(theta) on 180 angles, largest radius 1,
  computed once: the 9-sided cookie (the HypnOS mark, `branding/hypnos/make-logo.py`'s `cookie_radius`), soft burst,
  pentagon, pill, sunny, 4-sided cookie, oval, and a circle, with the boot animation's definitions (its `_shapes`).
  Two shapes morph radially, `r = a + (b - a) * p`, with p from a spring, so it may pass 1 and the outline goes a
  little beyond the target and back. A morph refills one Path the caller keeps: nothing is allocated per frame.
  - The loading indicator: from the moment a game or app is chosen until the launcher is hidden (`onStop`), its
    start fails, or 10 s pass, its tile (or dock icon) dims under a scrim and Material 3's loading indicator morphs
    on it in the primary color: soft burst, cookie, pentagon, pill, sunny, 4-sided cookie, oval, a new shape every
    650 ms on the {0.6, 200} spring, a quarter turn per morph, one slow turn every 4666 ms on top. It pops in on a
    spatial spring and fades on an effects one.
  - Focus on small round things: a dock icon and a drawer icon morph from a circle into the 9-sided cookie (turning a
    lobe's width as they do) on the focus's spatial spring, and back when the focus leaves; the focus ring
    follows the same outline.
- **Focus (top screen).** The row is laid out from one spatial spring, the focus's place along it: as it goes from
  one tile to the next, the tile left gives its size to the next one, so the row's length never changes and the
  row scrolls with the same value (the focused tile stays about a third of the way in). The focused tile's own
  size rides a second, bouncier spring (spatial fast), so it pops a little past its size and settles. The ring and
  glow travel with it.
- **Focus (bottom screen).** The ring glides on spatial fast springs; the focused cell or card grows and the one the
  focus left shrinks back on its own spring (no cut).
- **Press.** A (or a tap) squeezes the focused tile or icon to 0.94 on the spatial fast spring, which springs back
  as soon as it is nearly there: one short squeeze, not a bounce animation.
- **The hero and the scene.** A new name fades in (effects) and rises 12dp into place (standard spatial) while the
  one before fades out; the scene's tint and picture crossfade on slow effects springs.
- **Tabs (top screen).** The shown tab's pill opens to its name on a spatial fast spring as the one before closes
  to a circle; the strip scrolls on a spatial spring. The new tab's row fades in and slides in from the side it
  came from; the row before fades out where it was.
- **Sheets (top screen).** The options slide in from the right on a spatial spring over a scrim that fades in; the
  chosen row's highlight glides between rows.
- **The game page (top screen).** The cover flies from its tile in the row to its place on the page on a spatial
  spring (default, `TopView.pageIn`, run over 0 to 100 so it settles on pixels and keeps its small overshoot),
  its corners growing; the dimming, the screenshot and the panel fade in (effects) while the panel rises 24dp
  (standard spatial); the chosen pill's plate glides between pills (spatial fast). B runs it all back: the cover
  lands on the tile, which the row draws again only then. A hidden game's cover fades where it is instead.
- **The error chip.** Fades in and out on an effects spring; the hero's other chips fade back as it goes.
- **Tabs (bottom screen).** The new tab's content fades in and slides 32dp in from its side; the one before fades out
  at twice the rate.
- **Lists that change under the eye (bottom screen).** A search typed, or a Running card closed or new: what stays
  moves from where it was to its new place on one spatial spring (default; `Tile.was` holds where it was), what is
  new fades and grows in from 0.8, and what went is drawn where it was, fading and shrinking to 0.8, on an effects
  spring (no overshoot), at most 40 of them (those in view). A reload that changes nothing (the 3 s poll) moves
  nothing; a list changed while its tab is hidden is not animated.
- **Paging (top screen).** L2, R2 and the letter jump move the focus's place along the row on the same spring as a
  single step: the row sweeps to the new tile, only the tile left and the one reached growing or shrinking. A held
  D-pad glides the row flat (see Keys). A key that comes while the row moves carries its speed into the new target
  (`Spring.retarget`): the motion bends, it never stops for a frame.
- **The entrance** (`Entrance.java`): only at the launcher's first appearance after its process starts (after a
  boot, or a restart), never when coming back Home. At a boot the first window is drawn black under the boot
  animation, which then fades to black over 133 ms; the launcher waits for it to be gone (`service.bootanim.completed`,
  `init.svc.bootanim`, else `sys.boot_completed`, polled every 50 ms for 8 s at most, asking for no frame meanwhile),
  then, each group on its own springs: the scene out of black (slow effects), the hero at 60 ms (fading in,
  its text rising 16dp), the row's tiles from 140 ms one by one (40 ms apart, rising 32dp), the bar and the hints
  last at 420 ms. Settled at 870 ms. The bottom screen does the same: the search,
  the grid row by row and icon by icon, the tabs and status last. It costs only multiplied alphas and offsets (no
  layers): `Draw.fade` scales the opacity of everything drawn.
- **Animator duration scale** (Developer options) is read in `onResume` (`ValueAnimator.getDurationScale()`) and
  divides every spring's time: at 2x everything is twice as slow, at 0 nothing animates (the entrance is skipped and
  the loading indicator stands still).

## Performance

| Rule | How it is met |
|---|---|
| No allocation per frame | `onDraw` uses only fields: cached `Paint`, `Path` and `RectF`. Titles are cut to width once and cached on the `Tile` (`cut`/`cutFor`), as are the hero's lines, a tile's system code, glyph and accent (worked out in `setData`), the hints and a sheet's rows. The clock, battery percentage, place in the row and tab labels are strings built when they change, not when drawn. Springs are plain floats. |
| Nothing drawn at idle | `postInvalidateOnAnimation()` is called only while a spring moves (and while the loading indicator shows, at most 10 s). In the host render the springs settle in 7 to 42 frames, the entrance in 0.87 s, then no frame is asked for. While the entrance waits for the boot animation no frame is asked for either. The clock changes on `TIME_TICK`, once a minute. `TopLean` counts the wakes over a simulated idle minute: one (the clock), nothing posted, with TalkBack on or off, on the row, the game page, the options and the empty panel; a start's error chip ends itself with one wake. |
| Little work per frame | The widths of what is drawn each frame (the hints, the buttons' names, the clock, the badges, the cards' names) are kept in a small table in `Draw` (by the string, its size and its typeface; nothing allocated): text measured per frame went from about 37 to 0 at the median, 1 at p99 (`TopFilm ... logic`, every film). A settled frame drawn again measures nothing, a moving one at most 4 strings (`TopLean`). |
| No work at idle | There is no timer except the Running tab's poll, only while the tab is shown, backing off from 3 to 30 s and stopping 5 minutes after the last input (13 wakeups in an idle hour, checked by `SwitcherRulesTest`). Status comes from broadcasts and a network callback; an unchanged status draws nothing (`LeanTime`). |
| Bounded memory | Covers are decoded only for the cards near the view (`TopView.Listener.showing`: two screens' width of the shown row each side of the focus), at the focused tile's size (184dp, 424 px on the top panel), on one background-priority thread, into a 24 MB `LruCache`. A cover is decoded straight to the size it is drawn at (`Covers.decoded`: a power-of-two `inSampleSize`, then `BitmapFactory`'s density scaling for the rest, which scales while decoding): a 1500x2000 scan is 424x565 (0.9 MB) instead of 750x1000 (2.9 MB); a box much wider or taller than its card, drawn whole, needs only its longer side (2000x700: 0.2 MB, was 5.3). The cards near the view hold their covers up to 40 MB (`Covers.MAX_BYTES`; the least recently near the view lets go first, never one in view; a cover decoded after its card let go is not given to it): with 2000 games of 1500x2000 scans scrolled end to end, at most 39.3 MB held (43 cards), 63.3 MB with the cache, against 458 MB held by 160 cards before, whatever the library's size. When the system asks for memory (`onTrimMemory`): Home hidden (`TRIM_MEMORY_UI_HIDDEN`, a game in front) lets go of Art's cache and every cover not on the screen; in the background (`TRIM_MEMORY_BACKGROUND`) every cover and the screenshot too; they are asked for again when Home is shown. A card asked for again while its cover is on the way waits on the same decode (`Art.cover`), so a fast scroll queues no duplicates. The game page draws its cover 260dp tall, larger than the card's picture (a 3:4 scan: 1.06x): when the page opens it asks for its own decode at that size (`Listener.pageCover`, `Art.page`, in the same cache by size), draws the card's picture until it comes, and lets it go once the page has closed (`TopLean`: drawn at 1.000x once there). Icons are held by agent 3's `Apps` model. A Running card's snapshot is kept as wide as its card draws it (`BottomView.thumbW`: the large card's width, a small card's 174dp; `Switcher.Task.thumbnail(maxW)`). The bottom screen's worst case (300 apps, 2000 games, 12 tasks, 10 found covers), counted by `Lean`: 34 MB before round 3, 14 MB now (icons 18 to 7.1 MB with the cache, covers 4.7 to 0.8 MB, pictures 10 to 5.8 MB; 2000 games' tiles 0.5 MB, no pictures). The hero's screenshot is not in that cache: it is decoded in RGB_565 and sampled down to at most the view's width by 270dp (`TopView.BACKDROP_H`), so 1920 x 540 x 2 bytes = 2.1 MB at most on the Thor's top panel; the view holds the one shown and, while they crossfade, the one before (4.1 MB at worst), and recycles the rest. A cover standing in for a missing screenshot is the tile's own bitmap: no second copy. No WebView, no Compose, no AndroidX. |
| Few waits on the main thread | The library, covers, icons and snapshots are made on workers. Back to the game (B, Home, the Thor button), a Running card brought back or closed, the game's end check and the Running list read the task list and move tasks on threads of their own, and take the outcome on the main thread. Starting a game or an app from a card is on one thread of its own too (`Games.starts`: the launch table's entry, the game's file looked at on the card, its running task looked for and brought back, the URI grant, `startActivity`); the card's loading indicator shows from the press, a failure's toast and the indicator's fade come back on the main thread, and what the start decides (the game now played, its clock, GAME START) is set there. While a start is on its way another press is not taken (`Games.starting`). The player's name is read once on a thread. |
| Fast start | It is compiled with `speed` (`PRODUCT_DEXPREOPT_SPEED_APPS`) and not shrunk (a few dozen classes). Nothing reads the card or lists the apps on the main thread while Home is made: the storage is picked on the library's thread (its volumes are a binder call and the card's folders are looked at through FUSE, while vold may still be busy at boot) before the first read, and the apps are listed on a thread of their own (`Apps.warm`: the package manager's activity list and each app's label from its resources) while Home is made; the dock comes when they are (`Apps.ready`, the list before a change shown until the new one is made). Before: one `getStorageVolumes`, two to four FUSE stats and a `mkdirs`, then `getActivityList` and a label per launchable app (about 300 on a full device) on the main thread in `onCreate`. Home logs how long `onCreate` took on the main thread ("Home made in N ms"). |

Measured on a PC (`tests/preview.sh` runs `TopLean`; the films' times with `TopFilm <dir> "" <script> logic`):

| What | Before | After |
|---|---|---|
| Cover bytes, ten scans from 512x712 to 4000x5300 and two odd shapes, for a 424 px card | 25.3 MB | 7.2 MB |
| Covers held, 2000 games of 1500x2000 scans scrolled end to end (with Art's 24 MB cache) | 458 MB (482) | 39.3 MB (63.3) |
| On `TRIM_MEMORY_UI_HIDDEN` / `_BACKGROUND` | nothing let go | the cache and covers off screen / all, the screenshot |
| Text measured per frame, the seven films (median, p99) | 35 to 39, 39 to 47 | 0 to 1, 0 to 4 |
| `onDraw` without the rasterizer, host JIT, nav film (median, p99) | 80 us, 353 us | 63 us, 386 us |
| Wakes in an idle minute | not counted | 1 (the clock), nothing posted |
| Disk and package-manager calls on the main thread while Home is made | 4 to 6 + 1 per app | 0 |
| Boot animation textures held (`home-boot.md`) | 72.8 MB | 0.20 MB for the first 98 s, 36.4 MB after (RGB_565, round 4) |

Host times are for comparing two versions on one PC, not a device's frame times.

Round 7, frame budgets on the bottom screen and first run (`BottomPerf budget`, `FirstRunPerf budget`, with the
shared `tests/java/Budget.java`: pinned to one core with `taskset` and a busy sibling thread, `onDraw` plus the
frame's step, p99 within the frame budget over 4 (4.17 ms at 60 Hz, 2.08 ms at 120 Hz); `PREVIEW_PERF=<dir>` writes
CSVs and a chart of each distribution). On the host, p99 of a frame's CPU time:

| Film | Frames | Inputs |
|---|---|---|
| Apps grid, 400 apps, scrolled end to end (the window's icons decoded) | 0.068 ms | 0.046 ms (a key) |
| Search over 5000 games, "mango kart" typed | 0.071 ms | 0.638 ms (a letter: the search) |
| Running, 12 cards, closed one by one | 0.035 ms | 0.153 ms |
| Tray, 8 chips, out, along and away | 0.025 ms | 0.075 ms |
| First run, language page (26) / time zone page (every zone), 120 Hz | 0.023 / 0.063 ms | 0.103 / 0.033 ms |

`BottomPerf scale` checks that the costs grow no faster than the library (100 to 1600 apps: the list told, 20
frames paged deep; 1250 to 20000 games: the library told, three letters typed; log-log slopes 0.45, -0.22, 0.83 and
0.37, at most 1.25, where 1 is linear).

Target: idle PSS at most 150 MB for both panels together. **Not measured** (no device). On a device:
`adb shell dumpsys meminfo org.hypnos.launcher` after a minute at the home screen. Check for idle frames with
`adb shell dumpsys gfxinfo org.hypnos.launcher reset`, wait 10 s, run it again: the frame count should not move.

## Why the native core was dropped

The first version of this launcher was BananaOS's Buildroot menu (`ui/`, C++) built with the NDK, driven over JNI,
and drawn by its own software renderer into two surfaces. It compiled, but it was dropped when the owner asked for a
launcher "heavily inspired by the look of Android 17":

- The look. That menu draws its own fixed theme. Android 17's look is the system's: dynamic color, its type, its
  shapes and motion. Drawing those natively would mean redoing what the platform already provides in Java.
- Cost. A software renderer copies whole screens into `ANativeWindow`s. Android's views draw with the GPU through
  hwui, and draw nothing when nothing changes.
- The build. Soong would have to build `ui/` with its dependencies (FreeType, image decoders) for Android, and a
  prebuilt `.so` would have to be updated by hand. Plain Java builds from source with nothing extra.
- Safety. A crash in native code takes down HOME on both screens with no Java stack.

What was kept of it: the launch table format (`android/system/launch.conf`, its expansion rules ported to
`LaunchTable.java` with the same tests), the systems list (`buildroot/board/thor/systems.conf`), the card layout
(`settings.conf`, `playstats.tsv`, `media/box`) and the hypnos-hwd protocol. `ui/` itself is untouched.

## How a game starts

`Library` reads the systems list and the card's roms folders (depth 2 unless a system is flat; `media`, `images`,
`videos` and `manuals` are skipped), on a worker thread, together with the card's `settings.conf`. Each folder's
`media/box` is listed once, not looked up per game and extension, and covers match whatever the case of their names,
as the card's FAT does (`Library.names`, host-tested). The storage is picked again (and everything read again) when a
volume is mounted or removed, since the persistent launcher often starts before the card is mounted, and when
all-files access is granted after the first start. Games copied while the launcher runs (over USB, with a file
manager) are found when Home comes to the front again, and every 5 s while it shows no games: `Core.rescan` compares
the times of the folders the last read listed and of their `media/box` (two stats a folder, `Library.stamp`,
host-tested) and reads the library again only if one changed (a game or a cover). After a game only the play stats are
read again (`Core.played`, `Library.withStats`: the same games with new counters), unless a folder changed.
`LaunchTable` finds the system's entry (with a variant, if `settings.conf` sets one) and expands `%ROM%`, `%CORE%`,
`%ROMTEXT%` and `%ROMKEY:k%` (these two read no more than the file's first 64 KB). `Games.launch` builds the intent (its URI grants and flags), on a thread of its own (`Games.starts`; the outcome is taken on the main thread), and starts it with
`ActivityOptions.setLaunchDisplayId` on the panel it was picked from. If the same game is still running it is resumed
instead. It then sends `GAME START <system> <perf>` (the system's `perf` from systems.conf, else `balanced`) to
hypnos-hwd and records the play in `playstats.tsv` (the play time, measured on the monotonic clock, is added when the
launcher comes back, and again for each stretch after the game is brought back with B, Home or its card, or past the
launcher from ThorMenu's switcher, seen as Home leaves the top screen with the game's task visible:
`Games.launcherLeft`; `PlayClock`, host-tested). The file is rewritten through a temporary that is synced to the card
before it replaces the old one, so a battery pulled mid-write never leaves it empty. When the launcher comes back and
the game's task is gone (closed from the Thor menu, quit from the emulator, killed), `Games.endCheck` sends `GAME
END`, so the clock profile returns to the menu's instead of staying at the game's (hwd keeps it across reboots).
The records and the GAME lines go out one at a time, in order, on one thread, so a game's `GAME END` never lands
after the next game's `GAME START`. Docked, the TV's games screen (`BottomActivity` on the TV) does all of this when
it comes back or goes out of view, since the top panel's Home stays hidden under the dark panel then; before, a game
played on the TV had no play time recorded and no `GAME END`. Unverified on device. The table is read from the APK's assets, then `/vendor/etc` and `/system_ext/etc` if present,
then `banana/launch.conf` on the card, with later entries winning.

A start that fails says why on the hero (the error chip above; a toast only where no screen says it, an app from
the bottom screen's drawer): no emulator set up for the system, the game's file gone (the library is read
again), the emulator not installed ("Set up": its store page), or installed without a screen that takes the
game (`Games.chip` and `Games.setup` carry the short words and the way). A game whose task is gone when the
launcher comes back within 5 s of the start (`Games.earlyExitCheck`: a refused ROM, a missing BIOS, a crash) is
reported as closed as it started, since the emulator may have said nothing. Unverified on device.

## Dock duties (`parity.md`)

- SECONDARY_HOME on the bottom screen and on an external display: `HypnosLauncherFrameworksOverlay` sets
  `config_secondaryHomePackage` to this package and `config_useSystemProvidedLauncherForSecondary` to true. It is
  installed only with HypnosLauncher (its `required`), so in Cocoon mode only Cocoon's overlay exists.
  `config_recentsComponentName` is not set: recents stay with the system.
- Games are launched on the display they were picked on.
- Stick lights: on focus change, `LEDS SCREEN <rrggbb>` with the focused card's average art color, at most every
  250 ms (a quicker move is sent when the 250 ms are up, so the lights end on the focused card; one thread
  sends them and keeps only the newest request). It follows the launcher's picture, not a game's. `LEDS FOLLOW` is
  ThorMenu's, since the launcher never changes brightness.
- The buttons: the pad's Home key is Android's HOME (the launcher comes forward; pressed again at Home, or docked at the TV's games screen, back to the
  game). B at Home's root goes back to the running game too, and does nothing without one (`Keys.back`, on the release
  of a press whose down no view took; on the bottom screen once its search is closed; the game comes back on the
  display it is on, so a TV's game stays on the TV). The Thor button (the AYN key, `KEY_F24`; hwd's `EVENT home`) is
  ThorMenu's: with ThorMenu installed the launcher neither takes the key nor subscribes to hwd, so one tap never both
  opens the menu and brings the launcher over the game. Only without ThorMenu does `ThorButton` act on it (a tap: the
  launcher, or back to the game); the pad's mode button does the same while the launcher has the focus. A press
  whose release hwd never sent (the daemon restarted mid-press) or that Android cancelled (the focus gone mid-press)
  is forgotten without a tap, so the next press still taps. A hold and
  APP_SWITCH are ThorMenu's. Unverified on device.
- `SUSPEND`/`RESUME` for the lights: **not done**. They are not sent by the launcher.

No SELinux change is needed: it runs as `platform_app` and talks to hypnos-hwd through the socket that
ThorMenu already uses (agent 5's policy).

## Fail soft: the crash guard and safe mode (round 9)

The launcher is persistent and HOME. When it crashes, Android starts it again at once, so a crash at every start
would be a crash loop with nothing on either screen. `Safe` (plain Java, checked by `tests/java/SafeTest`) stops that:

- **Caught at the top.** `App.onCreate` installs `Safe.guard` as every thread's default handler before anything else
  runs. A crash's report is logged line by line under the tag `hypnos-crash` (`adb logcat -s hypnos-crash`). The
  report has the thread, the exception with its causes and stacks, and `Core.state()`: safe mode, which screens are
  up, the library's size, the storage and whether a game runs. The report is also kept in
  `/data/data/org.hypnos.launcher/files/last-crash.txt` (the bring-up kit pulls it), and its time goes into
  `files/crashes`. Then Android's own handler ends the process as before.
- **Safe mode.** Two crashes within 60 s of the same boot (`Settings.Global.BOOT_COUNT` and the elapsed time, so a
  clock set by the network moves nothing) start the next process in safe mode, `Safe.on`. Core leaves out the window
  gestures. The screens leave out Open at startup, the first run, the backdrops and the stick lights. Each screen
  shows a calm notice, "Safe mode: restarted after a problem: some extras are off" (`safe_mode`, `safe_mode_body`, in
  the 12 languages). The options' "Restart normally" (`safe_mode_restart`) forgets the crashes and starts the launcher
  again. A start more than 60 s after the crashes is a normal one.
- **Nothing in it throws.** A crashes file of random bytes, 2 MB of lines, a folder in its place, a files folder that
  can't be made and a full disk (a real ENOSPC from `/dev/full`) each give a normal start, with no exception. Files are
  written whole or not at all (a temporary file renamed over).
- **Each part of the start on its own.** `Core.start` starts the storage callback, the apps' list, hwd's Thor button
  and the window gestures each through `Core.part`. A part that throws (a service missing or refused) is logged and
  the others start.

### What the top screen says when the start went wrong

Each fault has a host check that injects it (`tests/java/FailSoftTest`, in `tests/run.sh`) and a calm state on the
screen in the 12 languages (`tests/preview/TopSafe`, in `preview.sh`: English, the 12 languages, en-XA and ar-XB, font
scales 1, 1.3 and 2, both palettes; nothing over, off or cut, TalkBack reading each, high contrast, 0 bytes a frame).

| Fault | What happens | On the top screen |
|---|---|---|
| Two crashes within a minute | safe mode (`Safe`) | a notice under the status, "Safe mode", what it means; "Restart normally" first among the options |
| The storage full (under 2 MB free in `banana/` or the app's folder, measured at each read) | `Core.storageFull` | a notice, "Storage full: play times and favourites can't be saved until there's room" |
| No all-files access | `Core.emptyWhy()` is `EMPTY_NO_ACCESS` | the empty panel says so; its pill "Allow" opens the system's page for the launcher |
| The games' read threw (something on the card) | `Core.readFailed` | the empty panel, "Couldn't read the games"; its pill "Try again" |
| The storage service missing or refusing | `pickStorage` falls back to the shared storage | no games, or the shared storage's |
| A preference of the wrong type (a file restored or edited) | `Prefs` reads the default, logs it, removes the key | nothing: the default |
| `playstats.tsv` of random bytes, a folder, 2 MB of bad lines; a full disk while recording a play | `Library` reads none, keeps the old file whole | no play times for those games |

- **The notice** (`TopView.setNotice`) sits under the status, at the end side, never into the hero's half and above
  the row. It is a surface with an "i" in a ring, the title, and up to four lines (four only at font scale 2 in the
  longest languages). It fades in and out on the effects spring, and its lines are made when it is set, not in a frame.
  A sheet or the game page fades it out while it is open. When it reaches down to the action's row at a large font,
  the hero's chips that would run under it are left out (TalkBack still reads the facts). With no games (safe mode on
  a TV, the bottom screen off), the empty panel starts below the notice. When the panel is then too short, it leaves
  out its icon, then its folder line.
- **The empty panel** words its reason (`setEmpty`: no games found, no access, read failed), with its own pill. Its
  sentence takes up to three lines and breaks between Chinese and Japanese characters without a hyphen.
- **The bottom screen** says safe mode in its own status row (the bottom agent's `BottomView`). Its options can call
  `HomeActivity.restartNormally(Context)` for the same "Restart normally" (`R.string.safe_mode_restart`, shown only
  while `Safe.on`).

### The platform's rules (round 9)

- **Back on Android 16 and up.** The app is built in the tree and targets API 37. From API 36 predictive back is on
  by default: `KEYCODE_BACK` is no longer dispatched and `onBackPressed` is not called. The Thor's Back key would then
  close no sheet, leave no game page and go back from nothing. The `<application>` sets
  `android:enableOnBackInvokedCallback="false"`, so Back stays a key for every activity. The validator's bp check
  fails an app that handles Back with neither this nor an `OnBackInvokedCallback`. It also warns on an activity that
  overrides `onBackPressed` while the app has callbacks elsewhere but none for it.
- **Receivers.** `Status` registers its battery and Wi-Fi receiver with `RECEIVER_NOT_EXPORTED`. The validator warns on
  `registerReceiver` without a flag. `Apps.java` (the bottom screen's) is left: its actions are protected broadcasts.
- **The privapp allowlist** names exactly the privileged permissions: `REAL_GET_TASKS`, `START_TASKS_FROM_RECENTS` and
  `START_ACTIVITIES_FROM_BACKGROUND`. The validator reads the levels from frameworks/base. `MANAGE_ACTIVITY_TASKS`,
  `INTERNAL_SYSTEM_WINDOW`, `MONITOR_INPUT`, `REMOVE_TASKS` and `READ_FRAME_BUFFER` are signature (with recents, module
  or role) and need no entry. The validator warns on an allowlist entry that isn't privileged. It errors on an
  allowlist installed on another partition than the app (the launcher's are both on system_ext).
- **No runtime permissions.** A persistent app has no screen to ask on. `READ_EXTERNAL_STORAGE` (capped at API 32,
  never requested on Android 17) was removed. All-files access covers the card. The validator warns on a
  uses-permission capped below the platform.

## Permissions

The manifest asks for `MANAGE_EXTERNAL_STORAGE` (the card's roms; asked for at the first start), `QUERY_ALL_PACKAGES`, `REAL_GET_TASKS`, `START_TASKS_FROM_RECENTS`,
`REORDER_TASKS`, `REMOVE_TASKS`, `READ_FRAME_BUFFER` (task snapshots), `START_ACTIVITIES_FROM_BACKGROUND`,
`ACCESS_NETWORK_STATE` and `ACCESS_WIFI_STATE`. The platform certificate grants the signature ones. The privileged
ones are allowed in `privapp-permissions-org.hypnos.launcher.xml`. `CONTROL_DISPLAY_BRIGHTNESS` is not asked for.

Round 10's quick settings and notifications add `CHANGE_WIFI_STATE` (normal), `NETWORK_SETTINGS` (airplane mode),
`WRITE_SETTINGS` (brightness, Auto-rotate) and `MANAGE_NOTIFICATION_LISTENERS` (Allow), all granted by the platform
signature, and declare `Notices` as a notification listener (`BIND_NOTIFICATION_LISTENER_SERVICE`). The framework
overlay grants it notification access from the first boot (`config_defaultListenerAccessPackages`).

The window gestures add `SYSTEM_ALERT_WINDOW`, `INTERNAL_SYSTEM_WINDOW`, `MONITOR_INPUT` and `MANAGE_ACTIVITY_TASKS`.
All four are signature-level, so they need no privapp entry. The first run adds `org.hypnos.permission.FIRSTRUN`
(declared by `HypnosFirstRun`, `signature|privileged`: the platform signature grants it). Why each one is needed, and its fallback, is in
gestures.md, "APIs and permissions".

## Not done or not checked

- Never built in a LineageOS 24 tree. The Soong module was checked by reading against Soong's sources (`assets` with
  a filegroup `path`, the manifest genrule, `runtime_resource_overlay`), not by running Soong.
- Never run. The hidden APIs reached by reflection (`ActivityTaskManager.startActivityFromRecents`, `removeTask`,
  task snapshots) may have moved in Android 17. They fail soft: the Running tab falls back to the label and icon.
- PSS, frame times and the start time have not been measured.
- Play time is followed from the launcher's side only: a stretch begins when the game starts or is brought back (by
  the launcher, or past it, seen when Home leaves the top screen) and ends when Home comes back (docked: the TV's
  games screen, for both). Time spent in another app opened over the game (Settings from the Thor menu) counts as
  play until Home comes back. Never checked against a device's own task events.
- The first run (`FirstRunActivity`, `firstrun.md`) is written and tested on a PC; it has not run on a device.
- Round 4, never run on a device: `TaskWatch`'s registration (`IActivityTaskManager.registerTaskStackListener` by
  reflection from a platform-signed app holding `MANAGE_ACTIVITY_TASKS`; if it is refused the poll stays), the TV
  screen's covers asked for again at `onStart`, `Decode` against the real `BitmapFactory` (a partly written file,
  `inSampleSize` on a JPEG), High contrast text's setting read by reflection, and an Arabic font's digits (the PC's
  font has none: the pseudo-locale's numbers show as boxes in the host renders).
- The screenshots below are not from a device. See the next section.
- The spotlight look has not been seen on a Thor: the scrims' gradients on the real panels (banding), the sizes at
  arm's length and on a TV, and frame times with a full-screen picture and three full-width gradient passes are
  all unmeasured.
- The player's name comes from the device user (Android's Multiple users), whose name a fresh install leaves as
  "Owner", so most players see the HypnOS glyph until they name the user or set `player` in `settings.conf`;
  there is no place in the launcher to type it. `UserManager.getUserName` for the calling user needs no permission
  on recent Android; not checked on a device. A system's row is still one long row: L2/R2 page it and up and down
  jump a letter, but there is no game search on the top screen (the bottom screen's search finds games).
- The motion has been seen only in the host film. On a device: whether the boot animation's system properties are
  readable from `platform_app` (if not, the entrance waits for `sys.boot_completed`, or 8 s), that the entrance
  follows the boot animation's fade without a gap or overlap, the cost of a 180-point Path per morphing shape, and
  whether `onStop` comes soon enough after a game starts to end the loading indicator.
- The scene's picture has not run on a device: how long a decode takes from the card, the memory figures above
  (they are arithmetic, not a measurement), and the cost of drawing it scaled over the whole screen each frame
  something moves.

## Screenshots

`launcher-design-*.png` are made on a PC by `android/launcher/tests/preview.sh` with `PREVIEW_OUT` set. The
launcher's real `TopView` and `BottomView` (their `onDraw`, key handling and springs) are compiled against small
Java2D stand-ins for `android.graphics`, `android.view` and a few more (`tests/preview/shim`, never packaged), and a
driver (`tests/preview/org/hypnos/launcher/Preview.java`) presses keys and saves frames at the panels' sizes,
density 2. The palettes are the fallback (no wallpaper colors) and one made-up blue "system palette" read through
`Tokens.from`. The games and apps are made up and their pictures are generated. The font is Roboto from the PC, for
the renders only. Android's own text rendering and antialiasing differ: these are previews, not device screenshots.

With `PREVIEW_MEDIA=<dir>` the script renders a second set (`-media`) whose games come from a folder of your own
(`<dir>/<System>/<Title>.png` covers, `<Title>.snap.png` screenshots for the scene and the running cards), to see the launcher with
a real collection. Such a folder, and anything rendered from it, stays outside the repository.

With `PREVIEW_FILM=<dir>` it renders the motion as a film: about 22 s at 60 fps as numbered PNGs of both screens
composed as the Thor is held (the top screen above the bottom one at their real sizes, a 24 px dark hinge between),
and a `screens.txt` with the sizes, positions, frame count and the entrance's first frame. The script: 12 frames of
black (the boot animation's end), the entrance, a rest, moves right and left along "Jump back in", R1 through the
tabs and along a system's row, a game's details opened and closed, another tab paged with R2 twice and L2 once,
L1 back; the bottom screen's grid, a search typed (the grid narrows, the apps that stay moving) and cleared, its
Running tab, a card closed (the next one sliding into its place) and the list back, then Apps again; then a game
chosen (the press and the loading indicator). Only frames the views ask
for are drawn, as on a device. It uses `PREVIEW_MEDIA`'s games when set. No video is made by the script, and the
frames stay outside the repository.

The same script runs four checks without rendering: the views driven with the pad (`checks`: the tab strip and
its order, L1 and R1 with their wrap, left and right with their ends, the focused tile's size against its
neighbours', the hint bar's words in each place, details, favourites, options, a 313-game row paged with L2 and R2,
a held D-pad's speed-up and the letter jump, the avatar's letter or glyph, a swipe hiding the ring through a
reload until a key, the bottom screen's tabs, large card and close actions, a search and a closed card moving and
settling, a poll that changes nothing moving nothing, and that everything settles); `onDraw` allocates 0 bytes per
frame while the springs move and asks for no frame once they settle; the contrast of every text and surface pair
is 4.5:1 or more; and the focus check: when the lists change under it (a reload reorders the games played last or
adds their row, a task comes forward or is closed, an app is uninstalled) the focus stays on its game, app or task,
every key and the dock's handle work with no games at all, and a tap opens an app while a long press pins it.
Each script builds into a folder of its own (`mktemp -d`), removed when it ends, so runs can go side by side.

## Verified

- `android/launcher/tests/preview.sh`, the bottom screen's round 3: `Robust` 82 checks (font scale 0.85, 1, 1.3, 2;
  long names, emoji and combining marks; 0, 1 and 300 apps, 2000 games; nothing found; nothing running; the clock
  and the battery at 0, 5 and 100 and charging; the tray at each scale: no words over words, off the screen, over a
  picture or cut mid-character); `BottomA11y` 35 checks (the node trees of eight states at font scale 1 and 2 and of
  the tray, 48 dp targets, the actions, the focus in step, the events, nothing sent with TalkBack off); `Lean` 7
  checks (the icons' window, the pictures' sizes, a resting icon's circle four cubics, the worst case in bytes);
  `LeanTime` (onDraw over a 502-frame film of the drawer with 300 apps and 2000 games: median 110 us and p99 175 us
  before, 22 us and 65 us now on the host, the resting icons' 180-point circles being the hotspot; no frame idle).
  `PREVIEW_ROBUST=<dir>` and `PREVIEW_A11Y=<dir>` write the renders and the node trees.
- `android/launcher/tests/preview.sh`, the bottom screen's round 7: `FootFit` 2705 checks (the foot, above),
  `BottomPerf memory` 71 (every trim level on both tabs), `scale` 4, `budget` (eight budgets within 60 Hz / 4) and
  `cold` (fewer milliseconds and bytes to the first frame than before); `PREVIEW_PERF=<dir>` writes the budgets'
  CSVs, `bottom-budget.png` and `cold.txt`. `tests/run.sh`: `SwitcherRulesTest` (no wakes with a game in front),
  `AutoTest` (the cold start's reads off the main thread).
- `android/launcher/tests/preview.sh`: `StringsTest` 15 checks, `Nodes` 21, `TopA11y` 43, `TopStress` 38, `TopLean` 65
  and `TopLang` 218 pass (round 4: the languages, the hero's long name, the page's cover), then
  224 checks of the views driven with the pad (among them the game page's
  pills, values, Hide and B back to the focus, the cover's flight from the tile's size past its place and back,
  the error chip's 5 s and Set up, the empty panel's Rescan by key and by tap, Recently added, the bottom screen's
  L2 and R2 and its search finding games first); both views allocate 0 bytes per frame
  (2200 frames of the top view, 880 more with the game page and the error chip, 200 of the empty panel, 1560 of
  the bottom one) with their springs moving (counted under `-Xint`; a control run with an
  allocating text measure shows the count is not blind), ask for no frame while the entrance waits or once
  settled, and pass the contrast check (the lowest pairs: a chip on the scene 4.73:1, the playing card's title 5.25:1). The measured frames include the
  entrance, scene pictures arriving and crossfading, focus moves along the row, tab changes, the details and
  options sheets, a favourite marked, the dock's and drawer's circle-to-cookie morph, the bottom screen's tab
  crossfade, presses (the squeeze), the loading indicator morphing and fading out, L2 and R2, a held D-pad and the
  letter jump sweeping the row, a search narrowing the grid and widening it again, and a Running card closed and
  coming back; the game page opening and closing, its pills and values changing, the error chip coming and going,
  the Rescan pill pressed, the Apps grid paged with L2 and R2, and a search showing games' covers. The new pairs
  (the page's panel, the error chip's ink on the error color, the folder line) are 8.33:1 or more.
- `android/launcher/tests/run.sh`: the launch-table checks ported from the C++ tests, library fixtures (the backdrop's `media/snap`, `media/title` and none among them), and the real
  `launch.conf` against the real `systems.conf` (55 systems). Then agent 3's model tests (`tests/java/run.sh`), then,
  if `ANDROID_JAR` is set, all sources compiled against `android.jar` (platform 37.2). All pass.
- The manifest was linked with aapt2 37. The overlay's names were checked against `android` with
  `tools/gaming-lineage/overlay-compile.sh`.
- `tools/gaming-lineage/validate/run.sh` (see `reports/launcher.md`).
