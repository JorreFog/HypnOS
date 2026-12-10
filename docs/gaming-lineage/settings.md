# HypnOS settings: the hub, the Controller page, the button guide

The one place for HypnOS's own options (structure.md's roadmap R2, R3 and R5). It is on the bottom screen, drawn by
the Thor menu's own view, and is two levels deep: a list of pages, each with a value at its right; A opens a page,
which is the same kind of list; B goes back, and from the list closes.

**Nothing here has run on a Thor.** It was built and tested on a PC: `android/thormenu/tests/build.sh` compiles it
against the SDK, runs the host tests and draws it with the real drawing code. What needs a device is at the end.

Code: `android/thormenu/src/org/hypnos/thormenu/`

| Class | What |
|---|---|
| `HubActivity` | the window (a translucent activity, as the menu's), and the device's side: hypnos-hwd, the launcher's bridge, the properties, the storage |
| `HubModel` | the pages' rows, the navigation, what each change sends. Pure Java, tested on the host |
| `Remap` | "Remap a button": its two questions as a state machine, and the list it sends |
| `PadArt` | the drawing of the pad: beside the Controller page's rows, and the Help page itself |
| `Guide` | the Help page's words, from structure.md 3.2 |
| `MenuView` | the same view as the Thor menu, in a hub mode (`setHub`, `setPage`, `setArt`) |

and in the launcher, `HubBridge` (one file): what the hub asks the launcher, and the options sheet's call.

## Opening it

| From | How |
|---|---|
| Home, top screen | START, "HypnOS settings" (the options sheet's second-to-last row, above Android settings; `HubBridge.open`) |
| The Thor menu | Device tab, System group: "HypnOS settings". Controller group: "More controller settings" opens the Controller page |
| Anything else | the intent `org.hypnos.settings.OPEN` to `org.hypnos.thormenu`, extra `page` = `library`, `emulators`, `controller`, `screens`, `updates`, `help` or `about` (none: the list) |

`adb shell am start -a org.hypnos.settings.OPEN --es page controller`

The options sheet's rows, in order (`HomeActivity.optionIds`): Rescan games, Sort and filter (on a shelf that has
it), Collections, Game backdrops, Screen care, Show hidden games (while some are hidden), Backup and restore, HypnOS
settings, Android settings. In safe mode Restart normally comes first, and Sort and filter and Collections are gone.

The activity puts itself on the screen the Thor menu would open on (the bottom one; the top one when the bottom is
off; the TV when docked), so a caller needs no display logic. Structure.md also asks for a tile at the head of the
Apps grid: not done, the launcher's views are being reworked by someone else.

## The pad

| Button | Does |
|---|---|
| Up, down | move; past the last row to the bar (Back, Android settings), and round |
| Left, right | change the focused row (a slider, a choice); move along the bar |
| A | open a page; flip a switch; run an action |
| B | back one level; from the list, close |
| L1, R1 | on Help only: its three pages |
| X, Y | nothing here (in the Thor menu they are Close game and Screenshot, which have no meaning in settings) |
| Home, Thor | as everywhere: Home goes Home, Thor opens its menu |

The hub is the same view as the Thor menu, so a keyboard, a mouse or touchpad and another controller
drive it the same way (`thormenu.md`, "Input"): arrows, Tab and Shift-Tab, Page Up/Down, Home/End, Enter or Space =
A, Esc = B (back one level); hover lights a row, the wheel and a two-finger swipe scroll, a click = A, a right click =
a row's options; another controller's buttons, stick, hat and triggers as the pad's. While a button is being
remapped (Controller > Remap) the flow takes controller buttons only: keyboard keys and the mouse do nothing there, except Esc, which
cancels like B. After a keyboard key the foot line shows keyboard keys; after the mouse, no hints; the next pad press
brings the pad's glyphs back (a crossfade; nothing moves).

The foot line says what the focused row is and what the pad does to it, as in the Thor menu. A row that only shows
a fact (a version, a folder) offers nothing at the foot and does nothing on A.

## The pages, and where each value comes from

A row exists only where something real backs it. What structure.md's R2 lists and nothing backs yet is left out, not
drawn as a dead row: the tabs' order, hidden systems, what the TV shows, external display on connect, choosing the
emulator from the screen, a stick calibration entry.

| Page | Rows | Backend |
|---|---|---|
| **Library** | Games folder (shown); Rescan games, with the count; Game backdrops; Box art: how many games have none | the launcher: `HubBridge` `state`, `rescan`, `backdrop on\|off` (`Core.roms`, `Core.reload`, the `backdrop` preference) |
| **Emulators** | one row per system that has games: the app that starts it, and "not installed" or "No emulator set" | the launcher's launch table and settings.conf (`launch.<id>`, `core.<id>`), and the package manager. Shown, not changed |
| **Controller** | below | hypnos-hwd |
| **Game profiles** | per saved game, under its name: Performance, Fan, Frame rate, Extra dim, In-game display, Button remaps (each Not set or the game's), Delete profile (asked once) | hypnos-hwd `PROFILE LIST/GET/SET/CLEAR`; ThorMenu's own store (thormenu.md, "Per-game profiles") |
| **Screens and dock** | Navigation bar on the top screen (after a restart); the screens now: size, refresh rate, off | `persist.hypnos.navbar` (settable by `platform_app`: `android/homeboot/sepolicy`); `DisplayManager` |
| **Updates** | Back up HypnOS, Restore HypnOS (merge, asked once), asked of the launcher's bridge (`backup`, `restore merge`; [backup.md](backup.md)) and waited for on a thread of its own, never the menu's worker; after a restore every page is read again. This build. With an OTA feed in the build (`lineage.updater.uri` set and the Updater installed): Check for updates. Without: how to update, in four steps (RELEASE.md, "Updating") | the build's properties |
| **Help** | the button guide, below | none |
| **About** | HypnOS version, edition, Android, device, controller firmware, memory, internal storage, SD card | `ro.lineage.version` (else the build's display id), `ro.hypnos.edition`, `Build`, hypnos-hwd `PAD`, `StatFs` |

The screen modes, the refresh rate, "Controller plays on" and the face-button layout stay in the Thor menu (they
change in play, or were there already): no setting is in two places.

Without the launcher's bridge (Cocoon mode, or the launcher not running) Library and Emulators are dimmed on the list
and say why. Without hypnos-hwd the Controller page's rows are dimmed and say why, as the Thor menu's are.

## Controller

A drawing of the pad takes the left third of the page; the controls the focused row is about are lit on it (a color
fade and a small swell, on the menu's springs).

| Row | Kind | Line sent | Lit |
|---|---|---|---|
| Back button left, right | choice: Nothing, A, B, X, Y, L1, R1, L2, R2, L3, R3, Start, Select, Home, Screenshot, Volume up/down, Brightness up/down | `PAD M1 <function>`, `PAD M2 <function>` | the back button |
| Swap A/B and X/Y | switch | `PAD REMAP SET abxy=0\|1` | A B X Y |
| D-pad and left stick | choice: Normal, Swapped, D-pad is the stick, Stick is the D-pad | `PAD REMAP SET dpad=none\|swap\|to_stick\|from_stick` | both |
| Remap a button | the flow below | `PAD REMAP SET remap=<from>:<to>,...` | the button being changed |
| Stick dead zone | slider, 0 to 50 % in steps of 2 | `PAD REMAP SET deadzone=<n>` | both sticks |
| Stick response | slider, 50 to 300 % in steps of 10 (100: even) | `PAD REMAP SET curve=<n>` | both sticks |
| Invert left/right stick, sideways / up and down | four switches | `PAD REMAP SET invert=<lx,ly,rx,ry \| none>` (all four each time: they are one word) | that stick |
| Trigger point | choice: Quarter, Half, Three quarters, Full | `PAD THRESHOLD quarter\|half\|three_quarters\|full` | L2, R2 |
| Hold Home to go Home | switch | `PAD REMAP SET home_guard=300\|0` | Home |
| Mouse mode | switch | `PAD REMAP SET mouse=0\|1` | right stick, L1, R1 |
| Mouse mode shortcut | choice: Select + R3, L3 + R3, Select + L3 | `PAD REMAP SET mouse_combo=<codes>` | those buttons |
| Pointer speed | slider, 400 to 2400 px/s | `PAD REMAP SET mouse_speed=<n>` | right stick |
| Reset controller settings | action, asks once ("Press A again") | `PAD REMAP RESET` | |

The values shown are read from `PAD` and `PAD REMAP`. A switch or choice is sent at once; a slider's last value 200 ms
after it stops moving (each `PAD REMAP SET` restarts the daemon's layer, which a held d-pad would feel). A line the
daemon refuses makes the page read everything again, so the row shows what the daemon really holds. Rows need CAPS'
`remap` (the layer), `pad_m1` / `pad_m2` (the back buttons) or `pad` (the trigger point); without it a row is dimmed.

The outer radius (`outer=`), the fan curve and the lights' colour have no row: R3 does not list them.

### Remap a button

1. A on "Remap a button". The row reads **Press the button to change**.
2. Press it. It lights on the drawing, and the row reads **Now press what X should be**.
3. Press the button whose job it should have. Done: the row lists the changes ("X is L1").

Pressing the same button twice gives it back its own job. Buttons that can be changed, and be a target: A, B, X, Y,
L1, R1, L2, R2, L3, R3, Start, Select.

- **Home and Thor can never be remapped.** They are not among the buttons the flow listens to and cannot be a
  target, so Home always goes Home and Thor always opens its menu: there is always a way out.
- B can be remapped, so B does not cancel here. The flow ends by itself after 8 seconds without a press, on Back, on
  the bar's Back (a touch), and when the page goes away. Cancelled, nothing changes.
- While it listens, the d-pad is swallowed (the focus must not move) and a held button's repeats are ignored.
- How the buttons are told apart: the daemon looks its list up after its own A/B X/Y swap, and the pad's keys reach
  the app already remapped. So the flow first sends `remap=none` (the list is kept in the app), listens, and then
  sends the whole new list; cancelled, it sends the old one back. A key is taken by its kernel scan code, or by
  Android's key code when the event has none.

## Help: the button guide

The pad drawn in the middle, a label for each button on either side joined to its control by a line (A, B, X and Y
carry their letter instead). L1 and R1 page through **At Home**, **In a game** and **In the Thor menu**; the words
are structure.md 3.2's. A button with no job in a place has no label there. The chip under the tabs says what is not
on the drawing (Power and the lid; that HypnOS never takes Start or Select in a game).

Every label is drawn at the full font scale. `PadArt.guideScale` gives the labels
their room in steps:

1. Each side's column is as wide as its own labels, and the drawing sits between the two (a wider left column
   pushes it right). The drawing is made smaller, down to 120 dp wide.
2. Where that is still too narrow, a second line wider than its title wraps at the space that balances it into two
   lines (callouts). A label already narrower than its column stays on its lines.
3. Each label's slot is as tall as its lines, plus an equal share of what is left.
4. Where even that is not enough (font scale 2.0), Help lists the labels as rows ("L2: Page back", its second line
   as the value) beside the drawing. The focused row's button is lit on it, with the same three tabs.

At 1.3 the labels stay round the drawing in English and in each of the 12 translations. The layout is worked out into fixed arrays when the labels, the room or the words change, so drawing
still allocates nothing. `HubModel` asks the view
(`MenuView.guideFits`) when the page opens and again when the window's size changes. Checked by `Robust.helpScale`:

- At 1.3 and 2.0 each label is drawn at 1.3 and 2 times its size at 1.0.
- At 1.3 the labels are round the drawing, not rows. Right to left the drawing is not mirrored (its L1 is on its left), its box is.

Every word on these pages is a string resource (`thormenu.md`, "Languages, right to left, high contrast text"),
translated into 12 languages (machine-made: a native speaker reviews each before a release). Where a page's tabs
are too long for the header, as in Help's at 1.3 in a long language, the tab row scrolls and keeps the chosen tab
whole. A bar label that doesn't fit its pill takes two rows instead of being cut.

**Lifecycle** (`thormenu.md`, "Surviving the lifecycle"):

- HypnOS settings survives a process death: the page, Help's tab, the focus and the list's place come back from
  three ints each in the Bundle.
- It takes a font size, display size, language, direction or color change in place, where it was.
- It reads the Screens page again when a display comes or goes.
- It unregisters its observer and display listener in `onDestroy`.

The drawing is a diagram: the controls' places are schematic, not measured on a Thor. If the real layout differs
(which side of the screen the d-pad is on, where Select and Start sit), `PadArt.CX` / `CY` are the only numbers to
change.

## Look and motion

The Thor menu's, unchanged (thormenu.md): Theme17's tokens and springs, the same rows, focus highlight and bar. What
the hub adds:

- a page opens with its rows coming in from the right, staggered, and leaves to the left on B (the tab change's
  motion); its name fades and rises in;
- the pad's lights: a color fade (effects default) and a swell past its size and back (spatial fast);
- Help's pages slide like a tab's rows.

`onDraw` still allocates nothing: `HubPreview alloc` walks the hub (the entrance, a page opening, the lights, a
switch, a slider, the remap flow, Help's three pages, back, the exit) at 120 Hz and counts 0 bytes over about 2650
frames; a control run proves the count sees an allocation. Text contrast: every color pair the hub adds is 4.5:1 or
more on the HypnOS violet palette (`HubTests.contrast`), and a lit control is 3:1 or more against the body and
against a control at rest.

## Permissions and SELinux

- ThorMenu's manifest gains one line: `org.hypnos.launcher.permission.HUB`, a **signature** permission the launcher
  declares for `HubBridge`. Both apps are signed with the platform key, so it is granted with no privapp entry.
- `persist.hypnos.navbar`: `set_prop(platform_app, hypnos_homeboot_prop)` was already in
  `android/homeboot/sepolicy/private/property.te`, written for this switch.
- hypnos-hwd's socket: as before (`platform_app`).
- `HubActivity` is exported with no permission: opening a settings screen is what Android's own Settings allows
  any app. Nothing is changed by the intent itself.

No new SELinux rule. Unverified on a device, as the rest: that the property write and the provider call pass.

## Tests

`ANDROID_JAR=.../android.jar sh android/thormenu/tests/build.sh`

- `HubTests` (630 checks): `Remap`'s list rules; the hub's navigation (every page opens and comes back to its row,
  no page has a third level, the bar, a page named by the intent, Help's tabs); every Controller row's exact line,
  checked against the protocol's grammar; a held slider sent once; a refused line read back; the values read from the
  daemon; the remap flow (each state, the list lifted and put back, the timeout, Back, the page going away, B taken
  as a button, Home and Thor refused); Reset asking once; the other pages' rows; a device without the daemon, the
  layer, the back buttons or the launcher; the guide's labels; contrast; the Game profiles page (Not set, Use
  current, delete asked once, no hwd); Back up and Restore on their own thread, their answer kept over the
  read-again after a restore.
- `HubPreview alloc | control`: 0 bytes per frame, above.
- The screen reader and the font size, as the Thor menu's (`thormenu.md`): every page's items are virtual nodes with
  their roles, states and actions (`Nodes`; the pane title is the page's name, the pad drawing is an image that says
  what each button does), and every page holds up at font scale 0.85 to 2.0 with long emulator names and folders
  (`Robust`).
- `Lifecycle` (host) and `Survive` (preview): the hub's state across a process death, each configuration change in
  place drawn as a fresh hub, and the Screens page over a changing display list (`thormenu.md`).
- `HUB_OUT=<dir>` renders the pages (`hub-r3-*.png`); `HUB_FILM=<dir>` a walk through it at 60 fps.

## Not done, and to check on a Thor

| What | Why |
|---|---|
| The pad's real layout on the drawing | drawn from descriptions; see Help |
| The scan codes of the built-in pad's buttons | `Remap.button` expects the usual `BTN_SOUTH` .. `BTN_THUMBR` (304-318) from the "Hypnos Pad" uinput device and the real pad; check `getevent -l` |
| L2 and R2 as buttons to remap | they arrive as keys only when the Thor menu's Triggers row is "both" or "digital" |
| The layer stopping while the flow listens | with no other remap setting, `remap=none` lets the pad go and the real pad's device takes over for a moment; a press in that gap may be lost (press again) |
| `persist.hypnos.navbar` set from the app; the launcher's provider reached from ThorMenu | policy and permission are there, never run |
| The tile in the Apps grid; choosing an emulator; hidden systems; tab order; "Calibrate sticks" (the device's wizard has no activity name known here) | no backend yet, or the launcher's views are in another change |
| Emulators still installing at first boot | `org.hypnos.gamesetup`'s status is not read; the row says "not installed" until the package is there |
| A keyboard, a mouse and another controller on the hub | host-checked in the menu's view (`InputChecks`); not run on a Thor |
| The screen reader on the Thor | each item is a virtual node (`MenuNodes`), checked on the host; TalkBack itself not run |
