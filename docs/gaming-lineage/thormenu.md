# ThorMenu: the Thor button's menu

The AYN Thor has one button of its own, under the bottom screen (gpio-keys `KEY_F24`, Android `KEYCODE_F24`). On
AYN's stock Android 13 firmware a press opens AYN's menu on the bottom screen, over whatever is running. ThorMenu is
that menu for our LineageOS 24.0 build: the same controls, over a running game, back to play with one press.

Code: `android/thormenu/` (app, overlays, tests). Product fragment: `android/product/gaming/thormenu.mk`.

The sources (`android/thormenu/src/org/hypnos/thormenu/`):

| Class | What |
|---|---|
| `App` | the persistent process; holds the one `Menu` |
| `Menu` | the Thor key's presses, the menu's model (tabs, rows), each change sent to its backend on the worker |
| `MenuActivity`, `MenuView` | the menu's window and its view (drawing, motion, the pad) |
| `Row`, `Options`, `Confirm` | one line of the menu; the choices' names on screen and in the backend, a dimmed row's reason; the asked-once question (Close game, X on an app) |
| `Controls`, `Sys`, `Hwd` | every control's backend; the hidden framework calls; hypnos-hwd's client |
| `KeyHandler`, `ThorKey` | the key in system_server; its presses as tap and hold |
| `Tasks`, `Foreground` | the game, the switcher, Home, close and clean; the foreground packages for hwd's profiles |
| `Profiles`, `GameProfile`, `PerfTile` | per-game profiles (round 10: Save for this game, both halves, applied and given back); the Quick Settings performance tile |
| `Dnd`, `BatteryLeft` | Do not disturb while playing (an automatic zen rule); the battery's time left at the current draw |
| `BackupBridge`, `ThorBackup`, `Json`, `BackupFormat` | the Thor menu's area of HypnOS's backup ([backup.md](backup.md)) |
| `Dock`, `DockActivity` | dock mode; its dark top panel |
| `Recorder`, `DeepSleep` | screen recording; opt-in deep sleep |
| `Theme17`, `Palette`, `Shapes` | the look: tokens, dynamic colour, shapes |
| `HubActivity`, `HubModel`, `Remap`, `PadArt`, `Guide` | HypnOS settings: the hub, the Controller page, the button guide ([settings.md](settings.md)) |

**Nothing here has run on a Thor or in a LineageOS build.** What was checked, and how, is at the end.

## What the stock menu has

Stock's menu was not available here to look at; it is put together from reviews and from a community
LineageOS-on-Thor project whose author read the stock APKs (S5). Sources:

| Id | Source |
|---|---|
| S1 | retrohandhelds.gg, "AYN Thor setup guide" (read) |
| S2 | Steam Deck HQ, "AYN Thor review" (read) |
| S3 | publish.obsidian.md, "Thoughts on the Ayn Thor" (read) |
| S4 | retrohandhelds.gg, "AYN Thor update fixes a bevy of issues" (firmware 1.0.0.293, Nov 2025) (read) |
| S5 | a community LineageOS-on-Thor project: its screen-panel notes and its AYN key daemon (read in its repository) |
| S6 | LineageOS `hardware/ayn` lineage-24.0: AynParts (`res/xml/ayn_panel.xml`, `res/values/arrays.xml`, `utils/DisplayUtils.kt`) |
| S7 | DROIX and Notebookcheck reviews, as quoted by a web search summary (the pages themselves timed out: weaker) |
| S8 | HypnOS's own Linux quick menu (`ui/src/settings_quick.cpp`) |

### The button

| Press | Stock | Source | ThorMenu |
|---|---|---|---|
| Short | opens the AYN menu on the bottom screen | S1, S2, S3, S5 | opens ThorMenu (bottom screen; top when the bottom is off); a second press closes it, back to the game |
| Long | turns the bottom screen off (and on again) | S1, S5 (stock's dual-screen app toggled the bottom panel on the button's broadcast) | the same, at 2 s **while held** (stock's time isn't published; 2 s is what that project's users chose, S5) |
| Screen off | wakes the screen (firmware 1.0.0.293) | S4 | wakes it (the key handler), opens nothing |

How stock did it (S5): AYN's modified PhoneWindowManager sent the broadcast `action.tcc.button.key.event`, and
stock's dual-screen app acted on it. LineageOS has neither; ThorMenu's key handler takes their place.

### The controls

Stock's menu has three tabs, **Mode**, **Task** and **Settings** (S1, S7; S5 also names an "Application" tab).

| Control | Stock (tab) | Source | ThorMenu | Backend |
|---|---|---|---|---|
| Screens: Dual-screen display / Only top screen / Only bottom screen (stock's words) | Mode | S1, S5 | Mode: Screens | device states 0/1/2 (`DeviceStateManager`), each dark panel's touch let go by hwd `TOUCH` |
| Top screen brightness | Mode | S1, S2 | Mode | `DisplayManager.setBrightness(display, %, BRIGHTNESS_UNIT_PERCENTAGE)` |
| Bottom screen brightness | Mode | S1, S2 | Mode | same, the bottom display |
| Volume (stock: per screen, "for multitasking") | Mode | S1, S5 | Mode: one Volume (music stream) | `AudioManager`. **Per-screen volume: not done** (Android has one media stream; no per-display audio routing in LineageOS) |
| Assign an app to a screen | Mode / Task | S7 | Task: each app shows which screen it is on; the switcher brings it back there | `startActivityFromRecents` |
| Open apps, on which screen; switch to one | Task | S1, S7 | Task tab (the switcher; Cocoon has none, agent 3) | `getRecentTasks` + `startActivityFromRecents` |
| Statistics: FPS, CPU temperature, fan %, CPU clock, GPU, power (W), RAM | Settings | S1, S2 | header line: CPU % and °C, GPU %, RAM, fan %, W, battery %; once a second while open | hwd `STATS` (+ Android's memory and battery). **FPS: not done** (below) |
| Auto-lock (which screen the controller follows) | Settings | S1, S2 | Settings: Auto-lock (follows touch / top / bottom) | `InputManager.addUniqueIdAssociationByDescriptor`, as AynParts' "gamepad display focus" (S6) |
| Performance mode: Standard / Medium / High | Settings | S1, S2 | Settings: Power saving (ours) / Standard / Medium / High | hwd `PERF SET` balanced / performance / superdrastic (+ `GPUBOOST on` for High) / powersave; a profiled game's profile instead (below) |
| Fan: Quiet / Smart / Sports (+ custom curve, max in custom) | Settings | S1, S4, S7 | Settings: Quiet / Smart / Sports / Max | hwd `FAN MODE` quiet / stock / aggressive / max. Custom curve: not in the menu (hwd's trips profiles stand for it) |
| Clean memory | Settings | S1, S2, S5 | Task and Settings: Clean memory (shows MB freed) | `removeTask` + `killBackgroundProcesses` for every recent app but the game |
| Handle style: Xbox layout / Standard layout / Ban on use | Settings | S1 | Settings: Handle style | hwd `PAD LAYOUT xbox|nintendo`, `PAD IGNORE fffff|0` (agent 5). "Standard" = the driver's `nintendo` layout: **unverified** against stock's meaning |
| L2/R2 mode (Thor Settings > Controller) | (Thor Settings) | S1 | Settings: L2/R2 mode | hwd `PAD TRIGGERS` |
| Direct power supply (charge bypass) | Settings | S1, S2 | Settings: Direct power supply | hwd `BYPASS on|off` (agent 5: `qcom-battery/charging_enabled`, held above a battery floor); else LineageOS charging control (limit mode) |
| Vibration | Settings | S1, S2 | Settings: Vibration | `haptic_feedback_enabled`. Stock wrote `vibrate_on`, which does nothing on LineageOS (S5) |
| Ambient LED (stick lights) | Settings | S1, S2 | Settings: Ambient LED (Off / On / Battery / Game system) + LED brightness | hwd `LEDS MODE`, `LEDS LEVEL` |
| Force landscape | Settings | S1 | Settings: Force landscape | `IWindowManager.setIgnoreOrientationRequest` + `freezeDisplayRotation` on the top display |
| 120 FPS mode (top screen 60/120 Hz) | Settings | S2, S3, S5 | Settings: Frame rate (every rate the top panel offers: the panel found by its physical address, not the default display, which is the bottom panel in "Only bottom screen"; dimmed, "Top screen is off", while it is off) | `peak_refresh_rate` and `min_refresh_rate` both, so the rate is held |
| Back to the game | (the button again) | S5 | the button, B, or "Return to game" | the game's task to the front (focus back to its screen) |
| Home | (Android's Home) | | "Home" | HOME intent on the top display: Cocoon |
| Close the game | (Clean memory, the task list) | S8 (HypnOS's "Quit game") | "Close game" (asks once: press again within 3 s) | `removeTask` |
| Screenshot | not in stock's menu (an AynParts button mapping: S6) | S6 | "Screenshot" | the menu closes, then `KEYCODE_SYSRQ` injected (the framework's screenshot key) |
| Screen recording | not found in stock's menu | | Mode: Screen recording (ours): Start, or the time and Stop; a notification with Stop while recording | an auto-mirroring virtual display (CAPTURE_VIDEO_OUTPUT) into `MediaRecorder`; below |
| Wi-Fi, Bluetooth | not found in stock's menu (Android's shade) | | Settings: Wi-Fi, Bluetooth (ours) | `WifiManager`, `BluetoothAdapter` |
| USB: charging only / file transfer | no | | Settings: USB (ours) | `UsbManager.setCurrentFunctions` |
| Dock mode (the game on the TV, panels dark) | no (stock has DP output when docked: S4) | | Mode: a fourth Screens choice, while the ROM has a device state named `DOCKED` (agent 5) and a TV is connected | device state 3 + dark top panel + SECONDARY_HOME on the TV; below |
| Deep sleep (forced Doze with the screen off) | no | | Settings: Deep sleep (ours), **off by default, marked risky** | `deviceidle force-idle deep` / `unforce`; below |
| Flicker at low brightness (DC dimming) | no (confirm) | | Quick: **Extra dim** (Off / On / Auto) and **Extra dim strength** (ours, round 6) | Android's Extra dim: `Settings.Secure` `reduce_bright_colors_activated`, `_level`, `_persist_across_reboots`; Auto follows DisplayManager's brightness events. Below, "Extra dim" |

**FPS meter: in the in-game strip, not in the menu's header** (`hud.md`: the Quick tab's "In-game display" row; the
system's own per-task count, `WindowManager.registerTaskFpsCallback`; unverified on a Thor, hidden where it gives
nothing). What was written here before the strip existed: the game's frame rate lives in SurfaceFlinger (S5's project reads its frame timestamps
with root). A platform app has no public or hidden API for another app's frame times short of `dumpsys
SurfaceFlinger --latency`, which needs the `dumpsys` binary and a shell domain. Route for later: a small
SurfaceFlinger-reading helper in hypnos-hwd, or Android 17's `GameManager` frame-rate data if it exposes another
app's rate (not checked).

## The pad, touch and frame pacing

- **Pad**: up/down through the rows and on to the bar of four buttons (Return to game, Home, Screenshot, Close
  game); left/right change a row; A changes a choice/switch or runs an action; B closes (back to the game); L1/R1
  change tab; L2/R2 move a page. The left stick and the hat move as the d-pad does, repeating while held (below,
  "Input"). X is Close
  game from anywhere, except on an app's row of the Apps tab, where it closes that app (`Menu.closeRow`, as the
  bottom screen's Running tab; the game's own row stays Close game). Both ask once (`Confirm`, one question at a
  time): Close game's button says "Press again"; an app's row says "Press X again" in the error color for 3 s and
  the foot says what will close; the foot shows "X Close" beside "A Select" on every app row X can close. A dimmed
  row says why on a second line under its label, always (`Options.offShort`: "Hardware service not answering", "Not
  on this device", "Screen is off", "Top screen is off", "Only one refresh rate", "Not reported by Android"), and in
  a whole sentence at the foot while it has the focus (`Options.offReason`); Close game with no game behind the
  menu says "Needs a game running" there. A held button's repeats act only for
  the d-pad (rows, a slider): A, B, X, Y, L1 and R1 act once per press, so a held X never answers Close game's
  question by itself. Unverified on device.
- **Touch**: tap a tab, a row, a button; drag a slider; drag the list (past a 12 dp slop: what the finger went down
  on is not pressed then). A bar button (Resume, Home, Screenshot, Close game) is pressed as the finger goes down and
  acts as it lifts on the same button; slid off, it is let go and does nothing (round 8). Every target is 48 dp at
  least (`Nodes` checks it).
- **Keyboard, mouse, touchpad, other controllers**: below, "Input".
- **Light**: no libraries. The menu is one canvas-drawn view (`MenuView`): nothing is inflated or laid out when it
  opens; every string is made when its value changes, never in `onDraw`. The process is persistent (always warm).
  Backend reads and writes run on a worker thread; a dragged slider's writes are coalesced (only the last is
  applied). A job there that throws is logged and dropped, so it never ends the persistent process, which holds the
  screen state (dock mode, a screen turned off) for its life. Statistics: one hwd round trip a second at most (the
  next waits for the last answer), only while the menu is open.
- **No allocation per frame, checked**: `tests/build.sh` runs the unchanged `onDraw` on the host (`tests/preview`,
  Java2D stand-ins for Canvas/Paint/Path) for 950 frames covering every kind of motion (the entrance, focus moves, a
  press, tab changes, a choice and its wait, a switch's morph, a slider, the loading indicators, a page loading in,
  the exit), under `-Xint` so no JIT escape analysis can hide an allocation, and counts the thread's allocated bytes
  per frame: **0**. A control run with an allocating text measure reports about 2.6 MB, so the count isn't blind. It
  also checks that the view stops asking for frames once everything is at rest.
- **Motion**: below ("Motion"). Keys act on the model from the first frame; closing gives the game its focus back
  first (the overlay is made `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE`, or the game's task comes to the front), then
  the exit plays. The time from the key to the first frame: below ("Performance"); on the host only, so far, and the
  bottom-screen activity path pays an activity start on top.
- **The game's window is never relaid out**: the overlay is `MATCH_PARENT`, provides no insets
  (`setFitInsetsTypes(0)`), `FLAG_ALT_FOCUSABLE_IM` with `SOFT_INPUT_STATE_ALWAYS_HIDDEN | SOFT_INPUT_ADJUST_NOTHING`
  (no input method, no resize), hardware-accelerated in its own surface. It is only added when the menu opens, and it
  must be focusable then (the pad has to reach it); the game's window only loses focus.
- **Size**: 68.4 KB APK (116 KB `classes.dex`) built here with d8, unshrunk; the ROM's build runs R8 on it
  (`Android.bp`), which only shrinks it.
- **The game keeps running**: on another screen, Android resumes the top activity of every display (multi-resume),
  so the game is neither paused nor stopped while the menu is up. On the same screen, the menu is an overlay window:
  the game's activity keeps running; only its window loses key focus (an app that pauses itself on focus loss will).

## Input: a keyboard, a mouse or touchpad, other controllers (round 6)

The Thor menu and HypnOS settings are one view (`MenuView`), so everything here holds for both. The rules that don't
need Android (which kind of input an event came from, a stick held as a repeating d-pad, a trigger's thresholds, the
Guide button) are `Inputs.java`; the numbers it copies from Android (sources, tool types, key codes) are compared with
`android.jar`'s by `tests/host`.

| Action | Thor pad / any controller | Keyboard | Mouse / touchpad | Touch |
|---|---|---|---|---|
| Move the focus | d-pad, left stick, hat (repeat while held: 400 ms, then every 50 ms, Android's key repeat) | arrows; Tab and Shift+Tab through every row and bar button in reading order, and round | (hover lights, the focus stays: below) | tap |
| Change a row | left, right; A | left, right; Enter, Space | click | tap; drag a slider |
| Run an action, press a button | A | Enter, Space, numpad Enter | click | tap |
| Back (close the menu, or back one page in the hub) | B | Esc | (the system's Back, a mouse's back button) | the system's Back |
| A page of rows | L2, R2 (analog: past 0.5, let go under 0.3; or digital) | Page Up, Page Down | wheel (64 dp a notch), two fingers | drag the list |
| First, last row | | Home, End | | |
| The tabs | L1, R1 | Ctrl+Tab, Ctrl+Shift+Tab, Ctrl+Page Up/Down | click a tab | tap a tab |
| X on an app's row (close that app, asked once) | X | Delete | right click | |
| Close game, Screenshot | X, Y | (none: no keyboard convention; the bar's buttons) | click the button | tap the button |
| Open, close the menu | the Thor key; another controller's Guide/Home/PS button (below) | | | |

- **A keyboard**: the keys above act; every other key (a letter, the volume keys) is left to the window and the system
  (`dispatchKeyEvent` returns false for it), so nothing the system or a text field needs is taken. There is no text
  field and no search in the menu or the hub, so typing starts nothing. A held key repeats only where a list wants it
  (arrows, Tab, Page Up/Down); Enter, Space, Delete act once per press, as A does.
- **A mouse or touchpad**: the item under the pointer (a row, a bar button, a tab) gets Material 3's hover state
  layer (onSurface at 8%, fading in and out on effects fast) without taking the focus; a click moves the focus there
  and acts, as a tap. A dimmed row is not lit. The pointer is Android's hand over anything that acts
  (`onResolvePointerIcon`, `PointerIcon.TYPE_HAND`), the arrow elsewhere. The wheel (`ACTION_SCROLL`, `AXIS_VSCROLL`)
  scrolls the list 64 dp a notch (ViewConfiguration's own factor) on the list's spring, stopping at its ends; the
  focus stays where it is (the next key brings it back into view). A touchpad's two-finger scroll (Android 14+ gives
  it as one moving pointer classified `CLASSIFICATION_TWO_FINGER_SWIPE`) moves the list with the fingers and presses
  nothing. A right click is the focused thing's second action, as X: on an app's row of the Apps tab it asks to close
  that app; elsewhere it does nothing (it is consumed, so it is never turned into Back).
- **Other controllers** (Xbox, PlayStation, Switch layouts, by USB or Bluetooth): Android gives every one the same
  `KEYCODE_BUTTON_*` codes by position (A is the bottom face button, B the right one) and the same axes. The left
  stick and the hat (`AXIS_X/Y`, `AXIS_HAT_X/Y`) are read in `onGenericMotionEvent`: past half way on the stronger
  axis is that direction pressed once, then Android's key repeat while held; under 0.35 it lets go (no chatter at the
  edge); a turn to another direction takes a full push. ThorMenu reads them itself rather than leaving them to
  ViewRootImpl's joystick-to-d-pad synthesis, so the host checks drive the real path. The analog triggers
  (`AXIS_LTRIGGER`/`AXIS_BRAKE`, `AXIS_RTRIGGER`/`AXIS_GAS`, whichever is further) are L2 and R2 past 0.5, let go
  under 0.3; a digital trigger's `KEYCODE_BUTTON_L2/R2` does the same.
- **The A/B swap**: HypnOS's face-button settings (the Face buttons row: `PAD LAYOUT xbox|nintendo`, and the remap
  layer's `abxy=1`) act in the Thor pad's driver and in hypnos-hwd, below Android, so the menu sees the swapped codes
  and follows them with no setting of its own. Another controller has no HypnOS swap: Android's positional codes
  apply (on a Switch-layout controller the bottom button, labelled B, confirms).
- **The Guide (Home, PS) button of another controller** opens and closes the menu, as a tap of the Thor key:
  `KeyHandler`, loaded into system_server, sees every key before any window; it takes `KEYCODE_BUTTON_MODE` (what
  Android's generic and vendor key layouts give the Guide, PS and Home buttons) from a gamepad that is external and
  is not the Thor's own pad (its input descriptor), consumes it and tells ThorMenu (`Inputs.isGuide`). A hold does
  nothing (the Thor key's hold turns a screen off). With the screen off the key is passed on. A controller whose key
  layout gives its Home button `KEYCODE_HOME` instead goes Home, as Android does everywhere; where the key handler
  isn't loaded (hwd's route), the Guide button reaches only the focused app and opens nothing.
- **The hints follow the last input**, as Android's and Steam's do: after a pad press the foot shows the pad's
  buttons (A, the d-pad's sides, X) and the bar's and the tabs' badges (B, Y, X, L1, R1) are drawn; after a keyboard
  key the foot shows the keys (Enter, the arrow keys, Delete as "Del"/"Entf"/"Suppr"..., in outlined keys) and the
  badges fade out; after a mouse move or click, the foot shows the sentence alone. The next pad press brings the
  pad's back. A finger changes nothing (the Thor is held with the pad), nor does a key no device pressed (the back
  gesture's). The change crossfades (the foot's old hints out on effects fast, the new in on effects default; the
  badges on effects default from where they are) and nothing moves: each badge's room is kept.
- **Touch** on both screens is as before, plus dragging the list; every target 48 dp at least.

Checked on the host with real events (`tests/preview` `InputChecks`, 79 checks, in `tests/build.sh`): the same
action by the pad, the arrows and Enter, Tab and Space, a mouse click, a tap and another controller's stick ends in
the same state (the focus, every row's value, what the menu asked its host); the next tab by R1, Ctrl+Tab,
Ctrl+Page Down, a click and a tap; B, Esc and Back close it. Each key above; keys it doesn't use left to the system;
the hover (not the focus), a dimmed row unlit, the hand and the arrow, the wheel's spring with no jump and its ends,
two fingers, right click; a finger's drag; the stick's and hat's repeat, the triggers' thresholds and a closed menu
letting go of a held stick; the hints for each kind and their crossfade frame by frame with the bar and the tabs
where they were; and `onDraw` allocating 0 bytes over 320 frames of hover layers, crossfades and the wheel's scroll
(`-Xint`, with a control run that sees Java2D's allocations). The Inputs rules and `isGuide` in `tests/host`.

Only a device can show: that a USB or Bluetooth keyboard's, mouse's and controller's events reach the menu's window
on the bottom screen (the focused display); the wheel's and a real touchpad's feel; the hand pointer's look; that
each controller's Guide button arrives as `KEYCODE_BUTTON_MODE` from an external device (its key layout file).

## Extra dim (flicker at low brightness, round 6)

The Thor's AMOLED panels dim their backlight by pulse width at low brightness, which some people see as flicker.
Stock AYN firmware has no DC dimming (to confirm). HypnOS offers what Android has, in the Quick tab:

- **Extra dim** (Off / On / Auto) and **Extra dim strength** (a slider): Android's "Extra dim" (Settings >
  Accessibility > Extra dim, the system's Quick Settings tile), the same setting: `Settings.Secure`
  `reduce_bright_colors_activated` and `reduce_bright_colors_level`, which ColorDisplayService watches and applies at
  once as a color matrix over the whole picture (both panels: SurfaceFlinger's matrix is global). The slider covers
  the framework's own range (`config_reduceBrightColorsStrengthMin`/`Max`); the row is dimmed where the framework
  has none (`config_reduceBrightColorsAvailable`). So a player can keep the brightness higher (shorter dark pulses)
  and get the same darkness from Extra dim.
- **Auto** (HypnOS's): Extra dim on while the screen the game is on (the top panel; the bottom one when the top is
  off) is under 20% brightness, off again from 25% (a gap, so a slider dragged across it doesn't flicker it on and
  off). It follows DisplayManager's brightness events (`EVENT_TYPE_DISPLAY_BRIGHTNESS`), so it works whoever changes
  the brightness (this menu, the system's slider, adaptive brightness), and is watched only while Auto is chosen.
  When the panel it follows changes (the top one turned off or back, a device state swap), Auto's rule is applied
  again at once against the new panel's brightness (`Menu.refreshScreen`, round 8).
  Auto is kept in ThorMenu's device-protected settings and taken up again at ThorMenu's start.
- **Kept through a reboot**: On and Auto set `reduce_bright_colors_persist_across_reboots` to 1 (Android turns Extra
  dim off at boot otherwise); Off sets it back to 0. A change made in Android's own Settings or tile shows in the
  menu the next time it opens; while Auto is chosen, the next brightness change applies Auto's rule again.
- **Not DC dimming**: true DC dimming lowers the panel's drive current instead of its pulse width; that is the panel
  driver's (and its firmware's), not something Android or an app can do. Not attempted (`parity.md`, `add.dc_dimming`).

Checked on the host (`tests/host` `HostTests`): the slider's fraction and Android's level both ways within a range,
the row's three choices, Auto's thresholds and that it doesn't chatter as the brightness jitters across them, which
brightness it follows, what each choice writes, the rows in the Quick tab, the settings' names. The words in the 12
languages (machine-made, marked for native review) and every screen at every font scale by the existing checks.
Only a device can show: the dimming itself on each panel, the strength's direction (higher darker) and range, that
the matrix covers both panels, that Auto follows the system's own slider, and whether the flicker is gone to a camera
at 1/1000 s.

## Screen reader (TalkBack, Switch Access)

The menu and HypnOS settings are one drawn view each, so they give the accessibility services a tree of virtual
nodes of their own (`MenuNodes`, the platform's `AccessibilityNodeProvider`; no library, nothing shared with the
launcher):

- **One node per item on screen**, at the bounds it is drawn at: each tab (`ActionBar$Tab`, selected or not, in a
  `TabWidget` with collection info), the title, the statistics chip, the list (`ListView`, scrollable, collection info
  and each row's collection item info, group headings as headings), each row (a slider is a `SeekBar` with range info
  and its value said, a switch a `Switch` with its checked state, a choice a `Button` with its value as state, a
  dimmed row disabled with its reason), each of the four buttons, the foot's sentence, and Help's pad drawing (an
  `ImageView` saying what each button does). A row scrolled half out has a node only while its label is in the panel.
- **Actions do what the pad does**: click (A), accessibility focus (moves the pad's focus there), scroll forward and
  back (a page of rows), set progress and scroll on a slider (a step), dismiss (B), and "Close app" on an app's row
  (X, asked once).
- **Events**: focused when the pad moves, accessibility-focused, a value or state change on its row, scrolled, one
  throttled content change (100 ms) for everything else; the pane title is "Thor menu", or HypnOS settings' page.
  With no service on, nothing is built or sent and nothing is posted (no wakeups).
- **One focus**: the pad's highlight and the accessibility focus move together (both ways); a ring in the tertiary
  color is drawn only when they differ (the accessibility focus on a tab, the title, a button the pad is not on). A
  row still scrolling into view is followed once it is there.
- **Touch**: explore by touch (hover) enters and leaves the nodes; every target is 48 dp or more (the tabs' touch
  area is grown to 48 dp; rows are 52 dp, buttons 44 dp plus their gap).
- **Removed animations** (`ANIMATOR_DURATION_SCALE` 0) are honoured: every spring is at rest at once, the loading
  indicators stand still.
- The in-game strip is one `TextView`-like node whose text is its words: "60 FPS, 47°C, battery 82%, 14:05", with
  ", low" or ", charging" (`HudView.spoken`).

**Checked** (`tests/build.sh`, `tests/preview/Nodes.java`): 22 screens of the menu and HypnOS settings, 4660 checks:
every item has its node, labelled, with its role, state and actions, inside the view at the bounds it is drawn at
(no two nodes over one another, none for what is off screen); every action does what the pad does; the two focuses
together, the ring only when they differ, 3:1 or more over all it can be on in both palettes; events throttled and none with no service; hover; 48 dp targets; an idle minute asking for no frame and posting nothing; sixty
apps scrolled through with frames every 16 ms (the accessibility focus never left behind); and 0 bytes allocated in
`onDraw` over 280 frames with a screen reader on and the ring drawn. `NODES_OUT=<dir>` writes each screen's tree as
text and a picture with every node's bounds outlined. Not checked: TalkBack itself on a Thor (what it reads, in
what order), and whether the strip's untouchable window is among the windows a screen reader sees.

## Font size and long names

Every height grows with the system font size and nothing is cut inside a character: at font scale 1 the menu is
pixel-identical to before. Tabs, chips, rows (52 dp, or the label and its second line at the scale), buttons, the
foot line and the pad buttons' badges take the scale (`sp`); a text longer than its room is cut with "…" at a safe
place (`Fit.safeEnd`: never inside an emoji's surrogate pair or before an accent mark, at the last space when that
keeps most of it, no separator left hanging; a German word with no space is cut at a letter). A button's label and
the foot's sentence first shrink a little (to 85 %), then are cut. A row's value takes up to half the row; its label
never runs under the value, the switch, the track or the question.

The tabs and the bar's buttons never cut their words (round 5; M3's own ways of giving a label room):

- **Tabs.** Each tab is as wide as the widest label needs (96 dp at least). Where that is too wide for the header,
  each tab is as wide as its own label. Where even that is too wide (a long language at a large font), the row
  scrolls inside its outline, as M3's scrollable tabs do. The selected tab is kept whole and centred, springing with
  the selection. A label partly out of the row's room is not drawn rather than cut at the edge; its segment and
  divider show there is more.
- **Bar.** The bar is one row, unless a label any button can show doesn't fit its pill whole (Resume's "Close
  menu" with no game, Close game's question). Then it takes two rows of two, and the foot grows. Up and down move
  between the bar's rows; left and right go along it in order.

Both are worked out when the words, the bar or the width change, never in `onDraw` (`MenuView.layTabs`, `layBar`).
Only a single label wider than half the screen (font scale 2.0) still shrinks to 85 % and is then cut, the last
resort.

Help's labels take the full scale. Each side's column is as wide as its own labels, and the drawing sits between
them, made smaller down to 120 dp. Where that is still too narrow, a second line wider than its title wraps at a
space into two lines (callouts), and each label's slot is as tall as its lines. At 1.3 the labels stay round the
drawing in English and in all 12 translations. At 2.0 Help lists them as rows beside the drawing (see
`settings.md`). The cuts are kept in
a table of 128 (text, paint, size, room), so `onDraw` measures nothing it measured before and still allocates
nothing.

**Checked** (`tests/preview/Robust.java`): the menu's and HypnOS settings' 20 screens, including no app running and
sixty apps, at font scales 0.85, 1, 1.3 and 2.0, with everyday names and with long ones (a German label, a help
sentence with no space, a long game and app name, a long emulator name and folder): every text inside the view and
inside the card, pill or chip it starts on, none overlapping another, none cut inside a character; and the same in
en-XA and ar-XB (below), and in the 12 translations at 1 and 1.3. 307095 checks, 0 failed (the code before the
font-scale fixes: 565 failed in English alone). Round 5 adds two checks:

- No tab or bar pill holds an ellipsis, on every screen in en, en-XA and ar-XB at 1 and 1.3 and in each
  translation (600 screens). Round 4's view fails it: 102 failures, 228 pills cut.
- The two-row bar's pad navigation, and Help's scrolled tabs showing each chosen label whole. `ROBUST_OUT=<dir>` writes a contact sheet per scale. Battery 0 to 100 %,
charging, low, and the 12- and 24-hour clock are `HudTest`'s.

## Languages, right to left, high contrast text

**Words.** Every word ThorMenu shows or says (drawn text, TalkBack's labels and announcements, the recording's
notification, the Performance tile, the manifest's labels) is a string resource in
`android/thormenu/res/values/strings.xml`: 375 strings and 5 plurals, each with a translator comment saying where it
shows and how much room it has. The pad's button names (A, L1, Select...), HypnOS, Thor and Android's own names are
`translatable="false"`. Placeholders are numbered (`%1$s`), counts go through `<plurals>`, numbers through the
locale's `NumberFormat` (`Str.num`: "1.234 MB freed" in German, a decimal comma in the statistics chip), the
recording's time is `1:05` with the locale's digits, a name from outside (a game, an app, a folder) is put into a
sentence isolated (`Str.iso`, U+2068...U+2069, as `BidiFormatter.unicodeWrap` does) so a Latin name reads right in an
Arabic sentence.

`Str` is the pure-Java facade (`t`, `f`, `q`, `num`); on the device `Lang` reads the configuration's `Resources` and
layout direction, on the host `tests/strings/HostStr` reads the same XML (`tests/strings/GenR` makes the `R` ids for
the host builds; the ROM's come from aapt2). Words are resolved when rows are made (`MenuRows` for the Thor menu,
`HubModel` for HypnOS settings, `Guide` for Help) and kept until the configuration changes: Menu's
`onConfigurationChanged` applies the new language and makes the rows again with their values (`Menu.relang`), the
views take their own words once per change (`MenuView.words`, checked against `Str.generation()`), never per frame.
Only a new language or direction is a change of words (`Str.change`, round 8): a font, density, night mode, orientation
or window change (the strip appearing is one) keeps the words and their generation, so nothing is looked up again.
The accessibility pane title follows the language too.

**Right to left** (Arabic, Hebrew, Persian; the host's `ar-XB`): the menu and the hub are drawn mirrored as M3
asks: tabs and rows run right to left, labels start at the right, values and switches at the left, sliders fill
from the right, the foot's hint groups swap, chevrons and progress follow. What is not mirrored: each text (drawn
the right way round inside its mirrored box; a cut English line keeps its ellipsis at its end), icons, covers and
the pad drawing (its L1 stays on its left). The pad keeps its meaning on the screen: left on the d-pad moves left,
the L1 badge stays at the left of the tabs; touch and the accessibility nodes' bounds are mirrored with the drawing.

**High contrast text** (Settings > Accessibility > High contrast text): `Lang.highTextContrast` asks
`AccessibilityManager.isHighTextContrastEnabled` (hidden: by reflection), else `Settings.Secure
high_text_contrast_enabled`, and an observer follows it while ThorMenu runs. Every text is then drawn pure white (a
light text) or pure black (a dark one) over an outline of the other color 0.16 of the text size wide, as Android's
own text views do; a text read at two thirds of its opacity or more is drawn opaque; a dimmed row stays dimmed.

**Checked** (host):

- `tests/host/Words.java`: no shown or spoken literal left in the Java (a scan of every string literal, an
  allowlist of names with their reasons: 375 found in round 3's sources, 0 now, a control proves the scan sees a
  sentence, a label, a count and a unit); every string has its comment, numbered placeholders, `%%` for a percent
  sign, plurals with one and other, and is used; German and Arabic numbers; en-XA about 40% longer and accented,
  ar-XB right to left.
- `Robust.java` runs every screen in en-XA and ar-XB at 0.85, 1, 1.3 and 2.0 too: nothing outside its card, over
  another text, or cut inside a character (128016 checks in all).
- `Locales.java`: right to left is left to right reflected item by item within 1 px (837 texts and cards; 160
  inside the pad's drawing kept as drawn in its mirrored box), no text drawn backwards in rtl or ar-XB; with high
  contrast every text is 7:1 or more against what is drawn behind it in both palettes (1862 texts, lowest 8.1:1;
  30 faded or dimmed texts left out); the same screens without it have 6 texts under 7:1 (the control).
- `onDraw` allocates nothing in ar-XB with high contrast on (`Preview alloc`, `HubPreview alloc` with
  `-Dstr.mode=ar-XB -Dhct=true`).
- `LOCALES_OUT=<dir>`: contact sheets of en-XA and ar-XB at font scales 1 and 1.3 in both palettes, and of high
  contrast. The host's Roboto has no Arabic-Indic digits: where ar-XB's locale writes them the renders show boxes.

**Translations (round 5).** `res/values-<lang>/strings.xml` exists for de, es, fr, it, pt-rBR, ru, pl, tr, ja,
ko, zh-rCN and ar. Each holds 350 strings and 5 plurals: every translatable entry, 4260 in all.

**They are machine-made.** Each file says so in its header. Before a release a native speaker must review each
language: its terms, its tone, and the room each string has. Until then they are a first draft to review, not
finished words.

How they were written:

- Android's and the platform's own terms are used where they exist (Einstellungen, Paramètres, 設定, الإعدادات).
- Names stay as they are: HypnOS, Thor, Android, the pad's buttons, app and emulator names, Wi-Fi.
- Placeholders are identical to the English, and `formatted="false"` is kept where the English has it.
- Each plural has every CLDR category its language uses: one/other in de and tr; one/many/other in es, fr, it and
  pt-BR; one/few/many/other in ru and pl; zero/one/two/few/many/other in ar; other alone in ja, ko and zh.
- Where a language ran long, the wording was made shorter. For example "Pomiń baterię" in Polish, "Retomar" in
  Portuguese, "Продолжить" in Russian.

**Checked** (host): `Words.translations`:

- every language file is there, with every translatable name and nothing that isn't;
- placeholders and the formatted attribute match the English;
- plural categories equal CLDR's for the language;
- nothing is left identical to English unless it is only names, or is on a per-language allowlist with its
  reason. 42 entries are the same on purpose, for example "Apps" in German and "Sticks" in French. A stale
  allowlist entry fails.

`Words.translationsInUse` checks the plurals as Android picks them: Russian 1, 3, 5, 21 and 12; Polish 22 and 25;
Arabic's few and many with Arabic-Indic digits; one form in Japanese; French 0 and a million; German "1.234 MB
frei".

Each script is drawn in a real host font (`tests/strings/Fonts`):

| Languages | Host font |
| --- | --- |
| Latin and Cyrillic | Roboto |
| Japanese | IPAGothic |
| Korean and Chinese | WenQuanYi Zen Hei |
| Arabic | DejaVu Sans |

With those fonts:

- `Robust` runs every screen in every language at font scales 1 and 1.3 with its full text checks: inside the
  view and the card, no overlap, nothing cut mid-character, every pill whole. It also checks that each drawn
  string's glyphs are in its font. That is 480 screens.
- `Locales` checks Arabic against its own words laid out left to right (the host mode `ar-ltr`), reflected item by
  item within 1 px. That is 1625 texts and cards on every screen at 1 and 1.3, and none is drawn backwards.
- `HudTest` checks the strip in every language: the longest strip fits, its glyphs are in the font, and Arabic's
  strip is mirrored.

`LOCALES_OUT=<dir>` also writes a contact sheet per language, palette and font scale (`lang-<lang>-<palette>-<scale>.png`).

Not checked: the translations' quality (that needs a native speaker per language, as above), Arabic shaping and
Noto's metrics on the panel (the host fonts stand in), the framework's own high-contrast outline next to ours.

## Surviving the lifecycle

Round 5 makes the menu, HypnOS settings and the dock panel survive what Android does to a process and its
activities.

**Process death.** `MenuView.saveState` saves the tab, the focused item and the list's place in dp.
`HubModel.saveState` saves the page, the list of pages' focus to come back to, and Help's tab. Each is three ints in
`onSaveInstanceState`'s Bundle, with no bitmaps. A view made again restores them before its first frame, at once,
with the focused row in view. A controller remap half done is put back (`HubModel.stop`), never restored halfway.

**Configuration changes, in place.** MenuActivity, HubActivity and DockActivity declare `locale`, `fontScale` and
`layoutDirection` as well as `density` and `uiMode` (night mode and the palette). On a change:

1. `Lang.apply` sets the new words and direction.
2. `MenuView.configure(density, fontScale, theme)` works out every size again and takes the words and the colors.
   It keeps the tab and the focus, keeps the focused row in view, and drops the old pad drawing and the text-fit
   cache.
3. The hub makes its page again where it was (`HubModel.reconfigure`). The menu's overlay gets the same from
   Menu's component callbacks, after the rows are made again in the new language (`Menu.relang`).

High contrast text has its own observer; it restyles the in-game strip too, as a new palette does (`Hud.restyle`).

**Closed by Android.** When MenuActivity stops under the menu (Home, another app brought over it, its task
removed) the menu ends as B does (`Menu.closed`, round 8): Close game's question is disarmed, the stats tick
stops, the icon cache is emptied. Before round 8 the question stayed armed, the tick ran and the icons were kept
until the next open.

**Displays turning off or going missing.**

- The menu shown on a display that leaves the list or goes dark closes, as when the screen goes off
  (`Options.menuLost`, from Menu's display listener).
- The next open finds a lit display (`Options.menuDisplay`): the top panel when the bottom is gone, the default
  display when the list is empty mid-change. When the display returns it is used again.
- HypnOS settings reads its Screens page again when a display comes, goes or changes.

**Every registration undone.** A `Subs` ledger holds each receiver, display listener, content observer, component
callback, task-stack listener, device-state callback and thread, each with its undo. `Menu.stop` closes it, the
last first; ThorMenu is persistent, so otherwise the process's end drops them. `HubActivity.onDestroy` closes its
own ledger. Round 4 never unregistered Menu's four receivers, its display listener, its high contrast observer, its
configuration callbacks, the worker thread, hwd's event thread, the task-stack listener or the device-state
callback.

**Checked** (host):

- `tests/host/Lifecycle.java` (75 checks; round 8's source checks among them):
  - Each register call in the sources has its undo: 14, plus 2 kept for their process's life with their reasons
    (system_server's key-handler thread, and `Lang.watch` itself). On round 4's sources: 8 failures.
  - `Subs` undoes in reverse, once, past one that throws.
  - The menu's display follows a changing list: the bottom panel dark, then gone, then back; the TV unplugged and
    plugged in again; no display at all.
  - The Screens page follows 2, 1, 0 and 2 displays.
  - The hub's state brings the same page, rows and Help tab back on a new model.
- `tests/preview/Survive.java` (85 checks; the pane title in the new language among them):
  - A view made again from the saved state is drawn the same as the one saved, item by item. This holds for the
    menu scrolled on its Device tab, the Controller page, Help's third tab, the list of pages and About.
  - Each configuration change done in place is drawn as a fresh view made in the new configuration, within 1 px,
    for the menu and the hub's Controller and Help pages. The changes are font scale 1 to 1.3, English to German,
    English to Arabic (the direction too), density 2 to 2.5, high contrast and the palette. A control shows that a
    view not configured is drawn differently.
  - The old pad drawing is collected after a change, and the heap is flat over 180 changes.

Not checked here: the system's own recreation on a real Thor (`am kill` in the background, then back; a font size,
display size and language change with the menu and the hub open), and a panel powering off under an open menu.

## Memory, CPU and wakeups

- **Icons**: the Apps tab's icons are drawn once into a bitmap the size they are drawn at (36 dp: 72 px, 20 KB) and
  kept in a cache bounded at 0.5 MB (`ByteCache`, least recently used out first) while the menu is open; the menu
  closing empties it (round 7: nothing of the Apps tab is kept between opens), and so do the system's memory call
  (`onTrimMemory` at any level while closed, from `UI_HIDDEN` while open; `onLowMemory`) and a package change.
  Before round 7 it was kept closed and emptied only from `UI_HIDDEN`, a level a persistent process is never sent.
  Before round 4: up to 24 whole app icons (an adaptive icon's layers, 216 px a side at density 2), drawn through
  their layers each frame.
- **onDraw**: no text is measured twice: 25 `measureText` calls a frame before, 0.1 now (the fit table above). On
  the host (`Preview timing`, the 950-frame scenario, Java2D's measuring, five interleaved runs of 38000 frames):
  median 14.4 to 11.3 µs, 99th percentile 44 to 36 µs. Host numbers, to compare changes, not the device's. The
  allocation check fails if `onDraw` measures text more than once a frame on average.
- **Wakeups**: the menu closed asks for nothing (no frame, no tick, no post; the view stops asking for frames once at
  rest); the statistics tick runs only while it is open. The strip in "Battery and time" wakes once a minute (see
  `hud.md`); with the screen off it listens to nothing but the screen's own broadcast. One documented wakeup of
  ThorMenu's own: the warm-up, once, 5 s after the process starts (below).
- **Opening**: the game's label is kept per package (cleared on a package change) and the launchers are looked up on
  the worker, so a warm open reads no package manager on the main thread. The game in front (the activity manager's
  running tasks) and the display the menu goes on (the display manager's displays) are kept by `Front`: marked
  stale by the task stack callbacks (moved to front, removed, stack changed, display changed), a display added,
  removed or changed and the device state, and looked up again on the worker; `open()` takes them as they are. Only
  a tap within a moment of a change (before the worker has looked) looks up on the main thread, as before, so a
  stale game is never used. On the host (`HostTests.front`, a stand-in costing 3 ms a call): round 3 made 80
  lookups on the main thread for 40 opens, 6.6 ms an open; now 0, 0.002 ms an open. The first frame waits on
  nothing new: the values are there before the key is pressed.

## Performance (round 7)

The menu opens over a game that wants every core and the GPU, so what it costs was measured at a pessimistic scale
on the host (no ART here): **`tests/perf.sh`** runs everything pinned to one core (`taskset -c 0`) shared with a busy
sibling process the script starts and stops itself, so the menu gets about half a slow core. `tests/build.sh` runs a
short version of it (`PERF=0` skips it); `OLD=<an older android/thormenu> sh tests/perf.sh` measures that tree with
the same harness in the same run (before/after); `PERF_OUT=<dir>` keeps every sample as CSV.

**What the numbers are.** `tests/preview` `Perf` runs the real `MenuView` (`onDraw`, its keys and touches) through the
Java2D stand-ins, on a canvas that only counts: the UI thread's part of a frame. On a Thor `onDraw` records a display
list and the RenderThread and the GPU make the pixels; no host number says anything about those. Each sample is timed
twice: the thread's CPU time (the menu's own cost on this core: the check) and the wall clock (that plus the
sibling's time slices: the scheduler's, which on a Thor is the top-app cpuset's and uclamp's business). The JVM's JIT
is not ART's: the first run (classes loading, the JIT compiling) is reported apart, five runs warm up, then 20 runs;
each run's p99 is printed to show the spread. Budget: a 120 Hz frame (8.33 ms) / 4 = 2.08 ms; a scenario's CPU p99
over it fails the run.

Host numbers (one run, 20 runs a scenario, 120 Hz frame clock; before = round 6, after = this round):

| Scenario | samples | CPU p50 | CPU p99 | worst | wall p99 | p99 spread over runs |
|---|---|---|---|---|---|---|
| Thor key to first frame (view made, model set, laid out, drawn) | 200 | 0.100 ms | 0.47 ms | 0.50 ms | 7.3 ms | 0.10-0.50 ms |
| the entrance's springs | 48000 | 0.009 | 0.024 | 0.23 | 0.029 | 0.014-0.056 |
| tab changes (R1, L1, three R1s 25 ms apart) | 38580 | 0.009 | 0.027 | 0.37 | 0.034 | 0.019-0.055 |
| focus moves (d-pad, 100 ms apart) | 7200 | 0.009 | 0.024 | 0.07 | 0.029 | 0.014-0.046 |
| Extra dim's strength dragged (a move a frame) | 6020 | 0.008 | 0.026 | 0.13 | 0.035 | 0.013-0.055 |
| its handle stepped by the pad | 6000 | 0.009 | 0.025 | 0.14 | 0.029 | 0.013-0.054 |
| the exit | 520 | 0.009 | 0.029 | 0.05 | 0.32 | 0.010-0.052 |
| a key's handling | 760 | 0.003 | 0.16 | 0.35 | 0.22 | 0.02-0.35 |
| a touch move's handling | 1220 | 0.001 | 0.18 | 0.42 | 0.39 | 0.09-0.42 |

Every frame's CPU p99 is about 1/80 of the budget, before and after alike (round 6's: 0.026 to 0.038 ms): nothing in
`onDraw` needed changing. The wall p99 of the first frame (7 ms) is the sibling's time slice landing in a 0.1 ms
piece of work, not the menu's. A dragged slider's handle is under the finger on the very next frame (no spring after a
finger: checked every frame), and a drag writes once per step crossed (18 writes for 17 steps: the touch down's and
one a step), not once per move.

**The first press after a start** (each a fresh JVM from a fresh copy of the classes, 7 runs, interleaved): the key
to the first frame took **242 ms** (median) before, nearly all of it `MenuView`'s classes loading and its drawing run
for the first time; ART pays the same kind of cost (class loading and initialisation, the interpreter until the JIT has
seen the code: the APK has no AOT profile). Now ThorMenu warms it up once, 5 s after its process starts
(`Menu.warm`, `MenuView.warm`: a menu made with throwaway rows and drawn, every tab and a focus move, into a
`RenderNode` recording that is discarded; skipped if the menu was opened first): **3.3 ms**. The warm-up itself takes
about 260 ms on this host, once, on the main thread, with no window and nothing kept. Any later press: 0.1 ms
(CPU p50), 27 KB allocated (the view, its paths and words; garbage after the close). `perf.sh` fails if the median
is over 40 ms.

**Memory while closed** (`Perf memory`): an open menu's view holds about 7 KB; the rows kept between opens (three
tabs, their words) about 8 KB; the view goes with the window. The Apps tab's icons (20 KB each: 10 apps 207 KB, up to
512 KB) were kept between opens: now they go when the menu closes and come back, drawn on the worker with the list,
when the Apps tab is opened again. `onTrimMemory`: a persistent process is only ever sent `RUNNING_MODERATE`, `LOW`
and `CRITICAL`, which kept the icons for good before; now every level empties the cache while the menu is closed, and
`UI_HIDDEN` and up while it is open (the view holds the icons it draws, so the next frame after a trim draws the same).
`HostTests` checks each level, open and closed.

**hypnos-hwd and the worker while the menu is open**: the statistics are asked for once a second by the tick only.
Before, every backend read (the open's, each tab change's) asked for `STATS` too, so the menu opened with two `STATS`
a few milliseconds apart, and the chip showed the CPU load of those few milliseconds (`STATS`'s `cpu` is since the
last call). Tab changes in a row queue one backend read at most (each is seven hwd round trips and a dozen binder
calls), and the Apps tab's list one read at most, so a slider's write never waits behind a queue of reads. Extra
dim's framework limits are read once, not four resource-name lookups per strength step.

**The in-game strip** (`tests/hud` `HudPerf`): a frame's CPU p50 0.002 ms, p99 0.008 ms; a tick (`HudModel.format`)
p99 0.001 ms; an hour shown: Full 3600 ticks and 1200 `STATS`, Battery and time 61 ticks and none. Hidden (no game on
the top screen, Off) nothing runs; new this round, with the screen off the battery's broadcasts and the frame-rate
callback are let go too (`HudModel.listening`, checked in `HudTest`), so it costs no wakeup while dark.

**Checked on the old code too**: the round's checks fail on round 6's sources (`Lifecycle`'s eight performance rules,
`HostTests`' trim levels, `HudTest`'s listening, `perf.sh`'s first press: 242 ms against 40).

**Only a Thor can say** (the commands to take the device's numbers, the menu on the bottom screen over a game):

- Frames: `adb shell dumpsys gfxinfo org.hypnos.thormenu reset`, open and use the menu, then
  `adb shell dumpsys gfxinfo org.hypnos.thormenu framestats` (janky frames, the 50th/90th/95th/99th percentiles,
  each frame's timeline). The game's own frames meanwhile: `adb shell dumpsys gfxinfo <game package>` and
  `adb shell dumpsys SurfaceFlinger --latency <game layer>`.
- The Thor key to the first frame, the warm-up, the worker and hwd: a trace with
  `adb shell perfetto -o /data/misc/perfetto-traces/menu.pftrace -t 20s sched freq idle am wm gfx view input binder_driver hal dalvik`
  pressing the key a few times (once in the first minute after a boot), then pulled with `adb pull` and opened in
  ui.perfetto.dev: from the key's input event (system_server's `interceptKeyBeforeQueueing`) to ThorMenu's first
  `Choreographer#doFrame` and its RenderThread `DrawFrame`, and whether `ThorMenuWarm` ran.
- Memory: `adb shell dumpsys meminfo org.hypnos.thormenu` with the menu closed, open on the Apps tab, and closed again
  (Java heap, Graphics, TOTAL PSS), and after `adb shell am send-trim-memory org.hypnos.thormenu RUNNING_LOW`.
- Wakeups with the screen off and the strip on: `adb shell dumpsys batterystats --reset`, screen off for 10 minutes,
  then `adb shell dumpsys batterystats org.hypnos.thormenu` (wakeups, CPU time).

## The look: Material 3 (Android 17), the launcher's tokens

The menu matches the launcher (agent 6), which follows Material 3 Expressive as AOSP Android 17 ships it; nothing
comes from Pixel assets or fonts. Every value is in **`android/thormenu/src/org/hypnos/thormenu/Theme17.java`**, a
small pure-Java class with the same values as the launcher's `android/launcher/src/main/java/org/hypnos/launcher/Tokens.java`:

- **Color**: the Material 3 dark roles from `android.R.color.system_<role>_dark` (API 34+: primary, secondary and
  tertiary with their containers and on-colors, surface, surface_dim, the five surface containers, on_surface,
  on_surface_variant, outline, outline_variant, error, scrim), so the menu follows the wallpaper or theme colors.
  Always dark. Read by `Palette.java` when the menu opens and on a configuration change (a theme change is one),
  never per frame. Host fallback: the HypnOS violet, as the launcher (primary `D2BCFD`; `branding/hypnos/make-palette.py`).
- **Shape**: corners 4/8/12/16/20/28/32 dp; the rows' container 28; full-pill buttons and chips; rows are 16 dp
  tonal cards (surfaceContainerHigh) that morph to 28 when focused; tabs are a segmented button whose selection
  slides; Material 3 sliders (16 dp track, rounded active part, 4 dp handle, stop dot) and switches.
- **Focus** (the pad): one highlight that springs between items. The focused item scales to 1.06, fills with
  secondaryContainer, its text becomes onSecondaryContainer, and a 3 dp primary outline sits 3 dp outside it.
- **Type**: the M3 type scale in sp, `Typeface.DEFAULT` (400) and `sans-serif-medium` (500).
- **Motion**: Material 3 Expressive springs only (next section).

Previews: `tests/build.sh` with `PREVIEW_OUT` (and Roboto files in `FONT_REGULAR`/`FONT_MEDIUM`) renders the menu at
1240x1080 with the host fallback colors. They are host renders of the real `onDraw`, not device screenshots.

## Motion

One motion philosophy for the whole OS (the boot animation, `android/homeboot/bootanimation/make-bootanimation.py`,
and the launcher use the same): Android 17's Material 3 Expressive motion. Everything that moves is a spring
{damping ratio, stiffness}, never a duration and a curve. The tokens are in `Theme17.java`:

| Spring | {damping, stiffness} | Used for |
|---|---|---|
| spatial fast | {0.6, 800} | focus moves, a press's squeeze, a switch's thumb, focus emphasis |
| spatial default | {0.8, 380} | the panel rising in, the tab selection sliding |
| spatial slow | {0.8, 200} | (token) |
| standard spatial fast / default / slow | {0.9, 1400 / 700 / 300} | content rising in, a page's rows, a stepped slider's handle, the panel sinking out |
| effects fast / default / slow | {1, 3800 / 1600 / 800} | opacity and color: the scrim, fades, colors, the exit |
| morph | {0.6, 200} | shape morphs (Material 3's loading indicator spring) |

Spatial springs (position, size, rotation, shape) may overshoot a little; effects springs are critically damped and
never do (both checked in `HostTests`). Text and content fade (effects) and rise (standard spatial): they never hop or
bounce. The springs are evaluated in closed form (no state, no allocation per frame), and time is animator time: it
is divided by `ValueAnimator.getDurationScale()`, and with animations off (scale 0) every spring is at its end at once
and the loading indicator stands still. A spring given a new target while it is still moving keeps its speed
(`Theme17.Spring.kick()` and `speed()`): the highlight, the list's scroll, the tabs' selection, slider handles and the
in-game strip's width never pause when a key comes mid-move.

- **Entrance** (drawn by `MenuView`, starting with its first frame): the scrim fades in (effects default); the panel
  rises 64 dp from the bottom edge, the Thor key's edge, and grows from 0.92 (spatial default, scaled about the bottom
  centre); then, staggered, each on its own spring: the tabs (30 ms), the title and statistics chip (60 ms), each
  visible row 35 ms after the one above (from 90 ms), the bar's buttons 35 ms apart (from 120 ms). Each fades in
  (effects default) and rises 12 to 16 dp (standard spatial default). At rest in about 0.6 s; keys work throughout.
- **Exit** (effects-led, about 215 ms): everything fades out on effects default while the panel sinks 24 dp and
  shrinks to 0.96 (standard spatial fast, at rest first). The window goes when the fade is at rest (`animateOut`'s
  callback), or 300 ms after it would have if no frame is drawn (the screen went off).
- **The window never animates**: `MenuActivity` is started with `FLAG_ACTIVITY_NO_ANIMATION`, its theme has no
  window animations (`windowAnimationStyle @null`), it overrides its open and close transitions to none and finishes
  with `overridePendingTransition(0, 0)`; the overlay window has none either. So nothing animates twice.
- **Tabs**: the selection slides (spatial default), the labels' colors fade (effects default); the new page's rows
  come in from the side they are on (32 dp, standard spatial default), fading in, 25 ms apart.
- **Focus**: the highlight springs from where it is drawn to the new item (spatial fast), its card corner morphs from
  16 to 28 dp; landing next to a group heading, or on the bar's end buttons, its overshoot is held at the item's edge; its fill and the text's color fade (effects default). A focused switch's thumb grows 2 dp.
- **Press**: A, or a finger on a row or button, squeezes the item to 0.94 and back on spatial fast (a press at its
  down, a release at its up but at least 80 ms later; the two springs added are exactly a spring retargeted).
- **Switches**: turned on, the thumb moves and grows from 16 to 24 dp (spatial fast), the track and thumb colors fade
  (effects default), and the thumb's shape morphs from a circle to the HypnOS 9-sided cookie on the morph spring,
  turning a quarter turn as it does; off, back to the circle. **Sliders**: a step by the pad springs the handle to its
  new place (standard spatial fast); a finger drags it directly. **Choices**: the new value fades in and slides in
  from the side it came from.
- **Loading indicator** (`Shapes.loading`, Material 3's): it morphs soft burst, 9-sided cookie, pentagon, pill,
  sunny, 4-sided cookie, oval, every 650 ms on the morph spring (progress overshooting past 1), a quarter turn per
  morph, and the whole turns once every 4666 ms. Shown wherever the menu waits, once the wait lasts 150 ms (so a quick
  answer shows nothing), fading in and out on effects default: a switch or choice being applied (a game's profile,
  hwd, a radio) beside its value; Clean memory while it cleans; the statistics chip before the first statistics; the
  switcher's page while its list loads (its rows then come in staggered).

**Shapes** (`Shapes.java`, the same design as the launcher's): Material 3's shapes as outline radius functions
r(theta) normalised to a largest radius of 1, the same definitions as the boot animation's: circle, the 9-sided cookie
(`branding/hypnos/make-logo.py` cookie_radius: 9 lobes, 0.11 deep, valleys rounded by 0.06, a tip up), soft burst
(a 10-point star, inner 0.78, rounded), pentagon (rounded), sunny (an 8-point star, inner 0.86), the 4-sided cookie,
and pill and oval on the diagonal. Worked out once (180 samples); a morph mixes two shapes' radii by its progress (past
1 allowed) into a Path the caller keeps (`rewind`, so its storage is reused): no allocation per frame.

**Checked** (`tests/build.sh`): `HostTests` checks the springs (effects never overshoot, spatial a little, standard
no visibly, the morph spring passes 1, the exit's spring rests in 200 to 250 ms) and the shapes (largest radius 1,
the cookie's tips and valleys as the logo's, a morph's ends and overshoot, the indicator's order); `Preview motion`
runs the real `onDraw`: the entrance at rest in 0.3 to 1 s, the exit letting go at 180 to 260 ms and asking for no
frame after, keys no longer taken while leaving, frames while a switch morphs and while a wait lasts, nothing moving
at duration scale 0 (closed on the next frame), and the exit twice as long at scale 2. `PREVIEW_OUT` renders
`thormenu-motion-*` PNGs mid-motion (the entrance at 40/100/180/320 ms, the exit, a tab change, a switch mid-morph and
enlarged, the loading indicators, a busy row, a press, the shape library); `PREVIEW_FILM=<dir>` renders the menu
opening, focus moving, a slider stepped, a tab change, a choice applied with its wait, a switch turned on, and closing,
at 60 fps as numbered PNGs. Host renders, not device recordings.

Not ours to animate: the Quick Settings tile (`PerfTile`: SystemUI draws it), dock mode's black panel
(`DockActivity`) and the apps the switcher, Home and Close game bring to the front (the system's own transitions).

## How the key reaches ThorMenu

1. **Key handler in system_server** (`KeyHandler.java`): LineageOS's PhoneWindowManager loads each class in
   lineage-sdk's `config_deviceKeyHandlerClasses` from the APK in `config_deviceKeyHandlerLibs` and gives it every
   key in `interceptKeyBeforeQueueing`, before any window; null consumes it (frameworks/base lineage-24.0
   `services/core/java/com/android/server/policy/PhoneWindowManager.java`, `dispatchKeyToKeyHandlers`; lineage-sdk
   `lineage/res/res/values/config.xml`). `ThorMenuLineageOverlay` lists ThorMenu's first and keeps LineageOS's default
   (LineageParts' gestures handler) second, since an overlay replaces a whole array. Nothing else in the Thor's
   product registers a handler (hardware/ayn, device/ayn/odin2thor, device/ayn/qcs8550-common at lineage-24.0:
   searched). LineageParts' handler only acts on touchscreen-gesture scancodes, and the Thor has no touchscreen
   gesture HAL, so it passes `F24` on either way. The handler consumes `KEYCODE_F24` (the game never sees it), and
   sends each edge as a broadcast to ThorMenu's persistent process, receivable only from a sender holding
   `INJECT_EVENTS` (system_server). With the screen off it wakes the screen instead.
2. **hypnos-hwd** (fallback): `EVENT home down|tap|release` (PROTOCOL.md), for a ROM without the overlay. Once the
   key handler has spoken, hwd's edges are ignored, so one press is never two (`ThorKey.java`, tested). If the
   daemon's connection ends mid-press (a restart), or Android cancels the key in the menu's window (the focus gone
   mid-press), that press is forgotten: no tap, no hold for a key that may be up, and the next press is not taken
   for an echo (tested).
3. **The pad's APP_SWITCH** (moorechip key 580): the key handler takes it too, whichever launcher is HOME (Cocoon or
   HypnosLauncher): a tap opens the menu on its Task tab (the switcher), a hold (500 ms) goes to the last app.
   Passed on, it would do nothing during play (PhoneWindowManager treats it as the recents key, and a launcher isn't
   focused while a game runs). A launcher's own switcher is still reachable from inside that launcher; agent 3's
   long-press overlay stays as a harmless fallback. With the screen off the key is passed on.

## Where the menu is drawn

Always on a lit display, chosen from the device state and each display's power state (`Options.menuDisplay`, 18
host checks): the bottom panel (stock), the top panel when the bottom one is off, the TV when docked, else whatever
is lit. The panels are told apart by their physical addresses (odin2thor `configs/display`: top
`4630946441858561667`, bottom `4630946482288158084`), not by display id: in "Only bottom screen" the bottom panel is
logical display 0 (`display_layout_configuration.xml`). Game on the other screen (the usual case): `MenuActivity`, a
translucent activity on the bottom display: launching it moves key focus to that display, so the pad drives the
menu; leaving brings the game's task to the front, which moves focus back. Game on the same screen: a
`TYPE_APPLICATION_OVERLAY` window over it, which takes that display's focus while up.

## hypnos-hwd commands ThorMenu sends

From `android/system/hwd/PROTOCOL.md`: `CAPS`, `STATS`, `PERF`, `PERF SET <p>`, `GPUBOOST on|off`, `FAN`,
`FAN MODE <m>`, `LEDS`, `LEDS MODE <m>` (the row's fifth choice, "Follow the screen", is `screen`: the colour the
launcher last sent with `LEDS SCREEN`), `LEDS LEVEL low|medium|high`, `LEDS FOLLOW <0-255>` (when the top screen
brightness row changes: the lights' level follows it), `SUSPEND` and `RESUME` (the screen going off and on:
the lights out so they don't keep the SoC awake), `SUBSCRIBE`.

The event connection (`Hwd.subscribe`): one that was up and ended is opened again at once (the daemon is restarted
by init at `vendor.post_boot.parsed=1`), and `PROFILE FOREGROUND` is sent again then; only a connection that never
opened, or was closed as it opened, waits 10 s (`Options.hwdRetryMs`). A Thor key event the daemon reports while the
screen is off is not a press of the menu's, nor is its release (`ThorKey.hwdLine(line, screenOn)`): waking the Thor
with its button opens nothing. With a profiled game in front whose profile sets the fan, the Fan row sends
`PROFILE SET <pkg> fan=..` as the Performance row does (`Options.fanLine`); a `PERF` reply of `steady` shows as
Balanced.

HypnOS settings' Controller page sends `PAD M1|M2 <function>`, `PAD THRESHOLD <name>`, `PAD REMAP`,
`PAD REMAP SET <words>` and `PAD REMAP RESET` ([settings.md](settings.md)).

Agent 5's parity commands (as in its `android/system/hwd/parity.c`): `PAD` → `OK layout=.. triggers=.. ignore=..
...`; `PAD LAYOUT xbox|nintendo`; `PAD TRIGGERS both|analog|digital`; `PAD IGNORE <hex>|all|none`;
`TOUCH top|bottom ON|OFF`; `BYPASS` → `OK on|off ...`; `BYPASS ON|OFF`. `CAPS` has `pad` and `bypass` where the
Thor has them.

Agent 9's per-game profiles: ThorMenu sends `PROFILE FOREGROUND <pkg> [<pkg>...]` (resumed packages, top screen
first) on every task change (a `TaskStackListener`, no polling), and on each reconnection to hwd; reads
`PROFILE ACTIVE`; while a profiled game is active the performance row sends `PROFILE SET <pkg> perf=.. gpuboost=..`
instead of `PERF SET`. It applies the events `EVENT profile <pkg> fps=N dnd=on|off` / `EVENT profile none`: the top
screen's refresh held at N Hz, Do not disturb on (round 10: through `Dnd`'s rule, below), both put back to the owner's
own values after (DND access is granted at first boot by `ThorMenuFrameworkOverlay`,
`config_defaultDndAccessPackages`). Round 10 adds `PROFILE SET` from Save for this game and the Game profiles page,
`PROFILE GET`, `PROFILE LIST`, `PROFILE CLEAR`, `PAD REMAP SET remap=.. abxy=.. dpad=..` (a game's buttons and the
owner's back), `CHARGE` and `CHARGE LIMIT <50-100>|off`. The owner's
refresh rates are recorded as they were, a setting never set as "unset", which is put back by deleting the setting
(not by writing 0, a value the display-mode code reads); an older record's 0 is taken as unset. Other rows (fan, lights) stay global during a game: hwd keeps such a change when the game's profile leaves that key unset, and undoes it when the game leaves if the profile sets it (gaming.md, "Per-game profiles"); no menu change is needed for that.

The game is never a launcher: the packages answering HOME and SECONDARY_HOME are looked up when first wanted and
again after any package is installed, updated, changed or removed (`Tasks.forgetHomes`).

## Permissions and SELinux

Platform-signed, privileged, `/system_ext/priv-app/ThorMenu/ThorMenu.apk` (the key handler's path), no shared user
id: it runs as `platform_app`. Agent 10 checked the compiled policy: `platform_app` may connect to hwd's socket,
and `system_server` may read `ThorMenu.apk` (the key handler's class loader). It writes no sysfs node. Signature
permissions it uses (levels read in frameworks/base `core/res/AndroidManifest.xml`): CONTROL_DEVICE_STATE,
CONTROL_DISPLAY_BRIGHTNESS, ASSOCIATE_INPUT_DEVICE_TO_DISPLAY, INJECT_EVENTS, SET_ORIENTATION, MANAGE_ACTIVITY_TASKS,
REMOVE_TASKS, NETWORK_SETTINGS, and for the in-game strip INTERNAL_SYSTEM_WINDOW and ACCESS_FPS_COUNTER (`hud.md`);
privileged ones are in `privapp-permissions-org.hypnos.thormenu.xml`.

## Dock mode

The Thor's device states (device/ayn/odin2thor `configs/display/device_state_configuration.xml`) are 0 DUAL_SCREEN,
1 TOP_SCREEN_ONLY, 2 BOTTOM_SCREEN_ONLY; agent 5 adds 3 `DOCKED` (docs/gaming-lineage/parity.md, "Dock": the bottom
panel off, the top panel kept as the default display, the TV extended). ThorMenu's part (`Dock.java`):

1. Offered while the ROM has a state named `DOCKED` and an external display is connected and lit
   (`Options.dockOffered`; `Display.getType() == TYPE_EXTERNAL`, a hidden getter).
2. The state is requested (a base-state override, held by the persistent process) and the previous one requested
   again on leaving, or when the TV goes away (a `DisplayListener`; a TV gone before the listener was in place is
   caught by a look right after it, and dock mode is not begun).
3. The top panel is made dark: brightness 0, a full-screen black `DockActivity` (OLED), hwd `TOUCH top OFF`
   (`Options.touchFor`); all undone on leaving.
4. The launcher's SECONDARY_HOME is started on the TV; the menu's Home button, and Close game once the game is
   closed, go there while docked. The menu opens on the TV.
5. The switcher brings apps back onto the TV (`startActivityFromRecents` with the TV as the launch display: that it
   moves an existing task there is AOSP's behaviour as read, not seen on a device).

The Thor key held while docked goes back to both screens (stock's hold: the way out of dock without a menu).

## Screen recording

No prompt and no MediaProjection: ThorMenu is platform-signed, so it holds `CAPTURE_VIDEO_OUTPUT` (protection level
`signature`), and DisplayManagerService lets it create an auto-mirroring virtual display
(`createVirtualDisplayInternal`: "Requires ADD_MIRROR_DISPLAY, CAPTURE_VIDEO_OUTPUT or ... MediaProjection",
frameworks/base lineage-24.0 `services/core/java/com/android/server/display/DisplayManagerService.java`). Its surface
is a `MediaRecorder`'s: H.264 in MP4, the screen's size with the long side at most 1920, 60 fps, about 15 Mbit/s at
1080p, saved to `Movies/ThorMenu` through MediaStore. The game's screen is mirrored
(`VirtualDisplayConfig.Builder.setDisplayIdToMirror`, hidden, by reflection; else the default display). The menu
closes first. Recording stops when the screen goes off, and when the recorder gives up by itself (an encoder error,
the storage full: `MediaRecorder`'s error and info listeners), so the row and the notification never go on saying it
records. Unverified on device.

- **Video only.** Game audio needs `AudioPlaybackCaptureConfiguration`, which needs a MediaProjection, plus a
  MediaCodec/MediaMuxer pipeline. Not done. (`REMOTE_SUBMIX` with CAPTURE_AUDIO_OUTPUT was not used: it can divert
  the speaker's audio.)
- **Indicator**: no system privacy chip shows for this path, so ThorMenu posts an ongoing "Recording the screen"
  notification with Stop (`POST_NOTIFICATIONS`, granted by `default-permissions-org.hypnos.thormenu.xml`).
- Windows marked `FLAG_SECURE` record black, as in any capture.

## Deep sleep (opt-in, risky)

Agent 6's design (docs/gaming-lineage/perf.md, "Deep sleep"). A Settings switch, **off by default**, its hint "Risky:
messages and downloads wait until wake". With it on, the screen going off forces Doze into deep idle at once; the
screen coming on (or ThorMenu restarting) unforces it. `DeepSleep.java` sends `force-idle deep` / `unforce` to the
`deviceidle` binder as a shell-command transaction (`'_CMD'`, the parcel `Binder.onTransact` reads), the same as
`cmd deviceidle ...` without a shell. DeviceIdleController checks only `DEVICE_POWER` (`signature|role`) for both
(`apex/jobscheduler/service/java/com/android/server/DeviceIdleController.java`). Deep idle must be enabled:
vendor/lineage's overlay sets `config_enableAutoPowerModes` true. **Unchecked**: SELinux must let system_server use
ThorMenu's pipe (`fd use`, `fifo_file write` on `platform_app`); if not, the command fails and is logged, nothing
else changes.

## Round 8: the audit

A fresh read of the whole app. Each fix has a host check that fails on the code before it.

| Found | Fix | Check |
|---|---|---|
| The menu closed by Android (MenuActivity stopped) left Close game's question armed, the stats tick running, the icons cached | `Menu.closed`, shared with `dismiss` | `Lifecycle` |
| Every configuration change (even the strip's window appearing) made the rows again and looked every word up | `Str.change`: words change only with the language or direction; `relang` only then | `HostTests`, `Lifecycle` |
| The pane title a screen reader announces stayed in the old language | `MenuView.words` sets it | `Survive` |
| The strip kept the palette and high contrast it was shown with | `Hud.restyle` from the palette and contrast watchers; `HudView.setTheme` redraws | `HudTest`, `Lifecycle` |
| The strip did not look again when displays or the device state changed, or the game moved display | `Hud.displaysChanged`, `onTaskDisplayChanged` | `Lifecycle` |
| Extra dim's Auto did not apply its rule again when the panel it follows changed | `Menu.refreshScreen` | `Lifecycle` |
| The stats line could say "Battery -2147483648%" (no battery reading) | the battery shown only within 0 to 100 | `HostTests` |
| A bar button acted as the finger went down | it acts on lift over the same button | `InputChecks` |
| Clean-up: a duplicate import, two schedulers and two preference objects where one does, backends loaded twice at boot, `setPadStyle` and `short_no_game` unused, stale comments | removed | the build |

Films (`tests/build.sh` with `PREVIEW_FILMS=<dir>`, `PREVIEW_FILM_SCRIPT`, `PREVIEW_FILM_PALETTE=blue`): round 8 adds
`menu-extradim` (On, the strength, Auto following the brightness, drawn with Android's Extra dim matrix),
`menu-input` (Guide, the pad, a keyboard, a mouse with its pointer, a finger, the stick), `menu-rtl` (Arabic at font
scale 1.3) and `menu-hud-modes` (the In-game display row; `hud-test.sh` with `HUD_FILM_MODES=<dir>` draws the strip at
the same moments, to put over it). Host renders, not device recordings.

## Fail soft and tell (round 9)

ThorMenu is persistent: if it crashes at start, Android starts it again at once, and a crash that comes back every
time is a loop that takes the Thor key with it. So every way in fails soft, and says so.

**One tag.** Everything that went wrong and was survived is logged under `ThorMenuCrash` (`Crash.java`):
`adb logcat -s ThorMenuCrash`. An uncaught exception is one line ("ThorMenu crashed on thread main (normal start,
crash 1 this minute, 17.0-...): java.lang.IllegalStateException: ... at org.hypnos.thormenu.Menu.start(Menu.java:212)")
before Android's own handler runs (the process still dies, as it must); a part that failed and was skipped is
"caught in <part>, kept going: ...".

**Crash record and safe mode.** The handler writes the time since boot of each crash to `thormenu-crashes` in
device-protected storage (eight kept, 4 KB read at most, a garbled or unwritable file is read as no crashes). Two
crashes within a minute since this boot: the next start is **safe mode**. Only the essentials run: the Thor key,
hypnos-hwd's connection, the screens' power, display and device-state watchers, contrast and configuration. Not
started: the per-game profiles (the foreground watcher and hwd's profile events), the in-game strip, Extra dim,
the start-up settings (auto-lock, landscape) and the drawing warm-up. Safe mode lasts until the Thor restarts (the
record is per boot), and is said in the log and on top of the Quick tab:

| | |
|---|---|
| Safe mode's row | "Safe mode" / "Restarted after a problem"; at the foot "Only the essentials run until the Thor restarts". Focused when the menu opens; A does nothing on it (a fact, not a control) |
| The strip's row | dimmed: "Off in safe mode" (the foot: "Off in safe mode, until the Thor restarts") |
| A part that failed in a normal start | "Some features are off" / "Part of the menu didn't start"; at the foot "Didn't start: In-game display · Thor button · Extra dim. Everything else works" (the parts by the names their rows use) |

All in the 12 languages (`notice_*`, `off_safe`, `short_safe` in each `values-*/strings.xml`), checked by
`FailSoft` (each translation present and different from English where English differs) and drawn by `Nodes`,
`Robust` and `Locales` at every font scale, right to left and with high contrast text (`menu-safe-mode`,
`menu-safe-mode-hud`, `menu-partial`).

**Start-up in parts.** `Menu.start` runs each part (`key`, `hwd-events`, `screen-power`, `record-stop`,
`packages`, `displays`, `device-states`, `contrast`, `config`, then outside safe mode `foreground`, `hud`,
`extra-dim`, `start-settings`, `warm-up`) in `part(name, ...)`: a RuntimeException or LinkageError (a hidden method
gone) is logged, the part's name kept, the notice shown. Work posted later is guarded the same way: the main-thread
Handler's `dispatchMessage` and the worker catch and log instead of crashing the process. If `new Menu` itself
fails in a normal start, the process crashes (the record counts it) so the second start is safe mode; in safe mode
it stays up idle: the menu does not open, the hub and the tile still work.

**Other ways in.**

- **The key handler** (in system_server, `KeyHandler.handleKeyEvent`): everything inside one `catch (Throwable)`;
  on failure the key goes on untouched and one line is logged. PhoneWindowManager catches `Exception` only: an
  `Error` (a `NoSuchMethodError`) escaping would end system_server.
- **Preferences**: `Prefs.getInt/getBoolean/getString/getFloat` read every key; a key of another type (a corrupt
  or hand-edited file) resets to its default and is logged instead of a `ClassCastException`.
- **HypnOS settings** (`HubModel.safeLoad`): a read that throws (the launcher's bridge refusing, a service gone)
  opens the pages anyway, each missing thing dimmed saying why; read again when asked.
- **Another app's intent** (`Extras`): HubActivity is exported; its extras are read in a try, so a malformed bundle
  opens the first page instead of crashing the persistent process (which any app could otherwise use to push
  ThorMenu into safe mode).
- **Recording**: before it starts, `Recorder.blocked` checks the user is unlocked (the Movies folder is
  credential-encrypted) and the shared storage has room for two minutes at the top bitrate plus 64 MB; if not, the
  row says "Storage full" / "Unlock first" for 4 s and nothing starts. A start that fails after that posts a
  notification ("Screen recording didn't start").

**Hidden APIs.** ThorMenu is platform-signed, so the hidden-API list does not block it; the risk is a method that
is not there on this build (`NoSuchMethodError`, `NoSuchFieldError`) or refuses (`SecurityException`). Each use is
inside a `catch (Throwable)` at the place it runs (not a field initializer, not a callback created in a try but run
later), and each has a visible fallback:

| Hidden API | Used for | If missing or refused |
|---|---|---|
| `ActivityTaskManager`, `TaskStackListener` | the foreground for per-game profiles; the strip following the game | no PROFILE FOREGROUND lines (the start-up notice names profiles); the strip stays where it was shown |
| `IActivityTaskManager.startActivityFromRecents` | the switcher bringing an app back | `moveTaskToFront`, else the app launched again |
| `TaskFpsCallback`, `WindowManager.register/unregisterTaskFpsCallback` | the strip's FPS | the strip shows no FPS |
| `DeviceStateManager`, `DeviceState`, `DeviceStateRequest` | screens on/off, dock mode | turning a screen off does nothing, logged; dock not offered |
| `SystemProperties` (`Sys.prop`, `Sys.setProp`) | the hub's About page, the navigation bar switch | the default value shown; the switch not saved |
| `TaskInfo.displayId`, `topActivityType` | which display a task is on, Home | the default display; not treated as Home |
| `InputManager.add/removeUniqueIdAssociationByDescriptor`, `Display.getUniqueId` | a controller to a screen | the Controller row's choice does nothing, logged |
| `IWindowManager` (`setIgnoreOrientationRequest`, `freeze/thawDisplayRotation`) | Force landscape | nothing changes, logged |
| `UsbManager.getCurrentFunctions/setCurrentFunctions` | the USB row | the row dimmed (no current value) |
| `Display.getType` | the TV (dock) | dock not offered |
| `VirtualDisplayConfig.Builder.setDisplayIdToMirror` | recording the game's screen | the default display is recorded |
| `LayoutParams.setTrustedOverlay`, `inputFeatures` | the strip passing touches through | the strip is shown without them |
| `PowerManager.wakeUp(long, int, String)` | the key waking the screen (system_server) | the key passes on |
| `AccessibilityManager.isHighTextContrastEnabled` | high contrast text | off |
| `ServiceManager.getService("deviceidle")` | Deep sleep | the switch does nothing, logged |

`FailSoft`'s scanner reads every source for a stand-in class (`tests/stubs`) or reflection and fails on one outside
such a try (with a control snippet that must give four findings).

## Platform integration (round 9 review)

Read against lineage-24.0's frameworks/base and the API 37 SDK, and checked by the validator where a rule can:

- **Manifest**: `targetSdkVersion` 37, `minSdk` 36. Every component with an intent filter says `android:exported`
  (HubActivity and the QS tile exported, the tile behind `BIND_QUICK_SETTINGS_TILE`; MenuActivity and DockActivity
  not). No foreground service (the process is persistent, so no FGS type is needed); no `<queries>` (it holds
  `QUERY_ALL_PACKAGES`, privileged). `directBootAware` with device-protected storage by default: up before the first
  unlock.
- **Receivers**: every `registerReceiver` passes `RECEIVER_NOT_EXPORTED` or a flag (the 5-argument form); none in
  the manifest.
- **Permissions**: each `uses-permission`'s protection level read in `core/res/AndroidManifest.xml`; the
  privileged ones in `privapp-permissions-org.hypnos.thormenu.xml` (the validator fails a missing one). The two
  runtime ones, `POST_NOTIFICATIONS` and (round 9) `BLUETOOTH_CONNECT`, in `default-permissions-...xml`: a
  persistent app has no screen to ask on, and without the second the Bluetooth switch did nothing.
- **Android.bp**: `certificate: "platform"`, `privileged: true`, `system_ext_specific: true`, so it installs at
  `/system_ext/priv-app/ThorMenu/ThorMenu.apk`, the path `overlay/lineage` gives system_server; `proguard.flags`
  keeps `KeyHandler`. The validator now checks all three against the overlay.
- **SELinux**: `platform_app` may connect to `/dev/socket/hypnos-hwd`; system_server may read the APK (agent 10's
  compiled-policy check). No change this round.

New validator rules (`tools/gaming-lineage/validate/lint.py`, fixtures in `tests/fixtures/bad/android/keyapp`): an
intent filter without `android:exported`; a permission nobody declares; a persistent app's runtime permission not in
default-permissions; `registerReceiver` without its flag where a filter names more than `Intent.ACTION_*`; the key
handler arrays pairing up, each path where the app really installs, the class in its sources and kept from R8.

## Bring-up on a Thor

`tools/gaming-lineage/bringup/thormenu.sh` (POSIX sh, adb only; `-s serial`, `-o report`, `--press` to send the
Thor key and look for the menu) prints PASS / FAIL / WARN per item and writes one report file to paste into an
issue: the device and build, the APK at the overlay's path, privileged and persistent, every manifest permission
granted, the process up as `platform_app`, both overlays enabled and the key handler array resolved, no "Could not
instantiate device key handler", hwd's socket labelled and ThorMenu subscribed, no `ThorMenuCrash` crash line or
FATAL EXCEPTION, not in safe mode, no start-up part failed, no SELinux denial for ThorMenu; then the package dump,
a logcat excerpt and the overlay list. Exit 0 all passed, 1 something failed, 2 no device or bad options.
`tests/thormenu-test.sh` plays recorded adb output of a good and a broken Thor through `tests/thormenu/fake-adb`.

## Round 9: findings

Each fix has a host check that fails on the code before it (run against 37de40a's sources: `FailSoft` 3 failures
plus the classes it needs missing; the validator's rules on the fixtures).

| Found | Fix | Check |
|---|---|---|
| A crash at start looped (persistent: restarted at once), taking the Thor key with it | crash record, safe mode after two in a minute, said in the menu | `FailSoft` crash record and handler |
| One failing start-up step (a service, a hidden method) ended the whole menu, silently | `Menu.part` per step; the notice names what didn't start | `FailSoft` notices, `Nodes`/`Robust`/`Locales` screens |
| A job posted to the main thread or the worker that threw killed the process | both catch, log and go on | `FailSoft` |
| The key handler could let an `Error` out into system_server | `catch (Throwable)` around all of it | `FailSoft` key handler |
| `TaskFpsCallback`, `TaskStackListener`, `DeviceStateCallback` made in field initializers or outside the try; `SystemProperties` called bare in the hub; reflection in `Lang` caught `Exception` only | each inside a `catch (Throwable)` where it runs | `FailSoft` hidden-API scan |
| A preference of the wrong type threw `ClassCastException` at start | `Prefs` resets it | `FailSoft` prefs |
| HypnOS settings' read throwing closed the hub | `HubModel.safeLoad`: pages open, each missing thing says why | `FailSoft` hub |
| A malformed intent to the exported hub crashed the persistent process | `Extras` | `FailSoft` intent |
| Recording started with the disk full or before the first unlock, and failed silently | checked first, the row says why; a failed start notifies | `FailSoft` recording |
| The Bluetooth switch did nothing: `BLUETOOTH_CONNECT` is a runtime permission nobody granted | `default-permissions` | validator (persistent app's runtime permissions) |
| The key handler's path, class and R8 keep were checked by nobody | validator rules | `validate-test.sh` |

Before and after: `before-after-sheet.png` (host renders, violet and blue, Arabic, German, Japanese) with the round's
outputs, not in the repository.

## Round 10: per-game profiles, Do not disturb while playing, the battery

### Per-game profiles

**Save for this game** (Quick tab, last row; dimmed with "No game running" when the menu was opened from Home) keeps
what the game in front runs with now, in two halves:

| Half | Keys | Kept by |
|---|---|---|
| hwd's | performance mode (with its GPU boost), fan, top screen's frame rate (`fps`) | hypnos-hwd, `PROFILE SET <pkg> perf=.. gpuboost=.. fan=.. fps=..` (android/gaming/profiles) |
| ThorMenu's | Extra dim (`dim`), the in-game strip's mode (`hud`), the button remaps (`remap`, `abxy`, `dpad`, as `PAD REMAP` has them) | ThorMenu's device-protected preferences, `profile.<pkg>` (`GameProfile.format`: sorted `k=v` words) |

hwd decides which profile holds (`PROFILE FOREGROUND`, as before) and says so (`EVENT profile <pkg> ...`); ThorMenu
then applies its half for the same package: Extra dim's mode, the strip's mode (held: the row edits the profile
while it holds, and the owner's own mode is untouched), the remaps (`PAD REMAP SET`). At `EVENT profile none` each
key the game set is given back to what the owner had (recorded once, `own_dim` / `own_buttons`, removed when given
back: `Profiles.step`). A ThorMenu that restarts mid-game reads `PROFILE ACTIVE` when hwd's connection opens again.
While a profile holds, a **Game profile** tag sits beside the statistics (a virtual node for a screen reader) and
the performance, fan, strip and Extra dim rows say "Profile" and change the profile, not the owner's setting.

**HypnOS settings > Game profiles** lists every saved game by name (hwd's `PROFILE LIST` and ThorMenu's store):
Performance, Fan, Frame rate, Extra dim, In-game display, each "Not set" (the owner's own is used) or the game's;
Button remaps ("Not set", or "Use current": the pad's remaps now); **Delete profile**, asked once (both halves; if
the game is in front, the owner's settings come back at once). Without hwd the page says why.

### Do not disturb while playing

Quick tab, **Do not disturb**: Off, On, Auto (on whenever a game is in front: `Tasks.isGame`, the app's
`CATEGORY_GAME`, or a game with a profile). It is an `AutomaticZenRule` of ThorMenu's (`Dnd`; "Playing games" in
Android's Settings > Modes, configured from HypnOS settings) with a `ZenPolicy` that silences notification sounds,
calls and messages, heads-up, the lights and the ambient screen, and lets media and alarms through: the game's own
sound plays on. ThorMenu sets the rule's condition true or false (`setAutomaticZenRuleState`), so Android itself
puts the owner's own Do Not Disturb back. A profile's `dnd=on` asks for it too. **No new permission or privapp
entry**: `ACCESS_NOTIFICATION_POLICY` was in the manifest and DND access is granted at first boot by the overlay's
`config_defaultDndAccessPackages` (round 3); without the access the row is dimmed and says so. An older ThorMenu's
recorded filter (`own_filter`) is put back once. Off in safe mode (the rule set off).

### The battery: time left, charge limit

**Time left** at the current draw: `BatteryManager`'s `CHARGE_COUNTER` (µAh) over `CURRENT_NOW` (µA), smoothed
(`BatteryLeft`: a quarter of each new reading, reset when the charger is plugged or the screen goes off). The
direction comes from the battery's status, never the current's sign (kernels differ), and numbers too small to be
µAh / µA are read as mAh / mA. Shown at the head of the statistics line ("Battery 82% · 3 h 5 min left"), and in the
strip's Full mode (`3:05 left`, hud.md). Nothing while charging or when either number is missing.

**Charge limit** (Device tab, Power): Off, 80, 85, 90 %. hypnos-hwd's `CHARGE LIMIT` (PROTOCOL.md) stops charging at
the limit and lets it start again 3 % under it, through the same node as Charge bypass,
`/sys/class/qcom-battery/charging_enabled` (kernel/ayn `qti_battery_charger.c`; LineageOS's Charging control uses
it too). **Not confirmed on a Thor**: the row is there only where hwd's `CAPS` says `charge_limit`, which it does
only when the node exists; anywhere else it is left out, not dimmed.

### Backup

The Thor menu's area of HypnOS's backup file (`backup.md`): `BackupBridge` answers the launcher on
`content://org.hypnos.thormenu.backup` (`call()` only; `org.hypnos.permission.BACKUP` checked in `call()` itself).
The area holds the strip's mode, Do not disturb's mode, each game's half kept here, hwd's profiles (`PROFILE GET`) and
the charge limit; a restore puts them back (merge or replace) and sends only lines built from whole words
(`ThorBackup.lines`: an edited file can't add a command). Never in the file: the owner's values recorded mid-game,
the zen rule's id. HypnOS settings > Updates has **Back up HypnOS** and **Restore HypnOS** (asked once), because the
launcher's options sheet is on the top screen: they ask the launcher's hub bridge (`backup`, `restore merge`) and
say "Didn't work", with where else to do it, if it doesn't answer. The launcher's `HubBridge` runs the same backup or
restore as Home's options and answers once it is done (at most 30 s; restoring is off in safe mode).

### Presses, before and after

Counted on the host model (rows in `MenuRows.build`'s order; a press is one button); "each time" is every play
session of that game.

| Task | Before | After |
|---|---|---|
| A game always on Max performance, Max fan, strip Full | 15 presses each time (Thor, 2 right, 3 down, 2 right, 4 down, 2 right, B), and 15 again to undo after | 20 once (the same, then 4 down and A on Save for this game); 0 each time, 0 to undo |
| Change one key of a saved profile | not possible in the UI (`PROFILE SET` by adb) | from the hub's Game profiles page: down to the row, left or right (3 to 8) |
| Silence notifications while playing | 3 touches on Android's shade each time, 3 to undo | 12 once (Thor, 8 down, 2 right, B: Auto); 0 each time |
| See how long the battery lasts | not shown | 1 (Thor: the statistics line); 0 with the strip on Full |
| Stop charging at 80 % | not possible from the menu (Android's Settings by touch, where LineageOS offers it) | about 17 once (Thor, R1 twice, about 12 down, right, B) |
| Back up HypnOS from the menu | not possible (the launcher's sheet, START on the top screen) | the hub's Updates page: down to the row, A |

### Tests and pictures

`tests/build.sh`: HostTests (616: the Save line, hwd's words back to rows, the store's text read back, PROFILE
ACTIVE, the hold/give-back step, BatteryLeft's units, smoothing and charging, the statistics line, `Dnd.want`, the
charge limit's choices, the new rows, the backup area and a hostile file), HubTests (626: the Game profiles page's
lines, Not set, Use current, delete asked once, no profiles, no hwd; the backup rows), and every earlier suite;
`hud-test.sh` (163: the time-left field). hwd: `tests/hwd-test.sh` (the charge limit's ~30 checks). Renders:
`tests/preview` `Round10 <dir> [violet|blue]` (`-Dstr.mode=ar` right to left): the Quick tab with a profile holding,
the Device tab's Charge limit, the Game profiles page and a delete asking, the Updates page's backup rows; made-up
games and art only.

### Not checked on a Thor (round 10)

- `CHARGE_COUNTER` and `CURRENT_NOW`'s units and sign on the Thor's fuel gauge (`dumpsys battery`).
- The charge limit's node stopping and restarting the charger (and that it doesn't fight Charge bypass: hwd holds
  charging off if either asks).
- The zen rule in Android 17's Settings > Modes, its policy letting the game's own sound through, and Android putting
  the owner's DND back when the rule goes false.
- `CATEGORY_GAME` on the emulators HypnOS installs (a profile counts as a game too).
- A profile's remaps applied as the game comes to front with the pad held (hwd's remap layer swaps mid-press).
- The launcher answering Back up / Restore from the hub, and a restore's lines reaching hwd.

## Checked here, and not

Checked without a Thor:

- `tests/build.sh`: compiles every source with `javac -Xlint:all -Werror` against the API 37 SDK `android.jar`
  (platform-37.0_r02) plus compile-only stand-ins (`tests/stubs`, copied signatures) for the hidden classes; runs
  534 host checks (`tests/host`: round 6's input rules and Extra dim, Inputs' numbers against `android.jar`'s, the motion tokens and shapes, the text cut (`Fit`), the icon cache, the tap/hold machine with both key sources, their
  echoes and hwd's restart mid-press, the backend name tables, hwd replies, rows, a dimmed row's reason and its short
  form, the asked-once question, profile events and the owner's rates recorded "unset", the PROFILE FOREGROUND
  line, the stats line, the open path (`Front`), touch per screen state, the menu's display per state, the panels by address, dock
  offering, recording sizes), 160 `FailSoft` checks ("Fail soft and tell") and 93 `ChordsTest` checks; runs the no-allocation and motion checks of `onDraw`
  (above, and "Motion"; 950 frames, including a row asking and dimmed rows with their reasons, and text measured at
  most once a frame; 43 motion checks, with X asking then closing on an app's row, its 3 s window, and a held
  button's repeats); 559 `HubTests` checks; 29067 `Words` checks (the 12 translations' among them); 75 `Lifecycle` and
  85 `Survive` checks; every kind of input (`InputChecks`, 82 checks and 0 bytes a frame: "Input"); the accessibility tree (5434 checks, and 0 bytes per frame with a screen reader on), the font
  scales, pseudo-locales and translations (343018 checks) and `Locales` (5425 checks), above; packages a real APK with aapt2, d8, zipalign and apksigner
  (build-tools 37); links both overlays.
- `tools/gaming-lineage/bringup/tests/thormenu-test.sh`: the bring-up script against recorded adb output (51
  checks); the validator's new rules against their fixtures (`validate-test.sh`).
- Every framework call, permission and protection level was read in frameworks/base lineage-24.0; the device
  states, keylayout and AynParts in device/ayn and hardware/ayn; hwd's commands in agent 5's and agent 9's code.

Not checked (needs the ROM build and a Thor):

- That Soong builds it (`platform_apis: true`, R8 with `proguard.flags`), and that system_server loads the key
  handler from the APK (log: "Could not instantiate device key handler" if not): `bringup/thormenu.sh` reports it.
- Round 9: safe mode after two real crashes (the record in `/data/user_de/0/org.hypnos.thormenu/files`), each
  hidden API's fallback on the real build, a malformed intent from another app, the storage check before recording,
  the Bluetooth switch with `BLUETOOTH_CONNECT` granted at first boot.
- That the menu activity on the bottom display leaves the top game resumed, and that "Return to game" moves key
  focus back (multi-resume and `moveTaskToFront` behave so in AOSP; not seen on this hardware).
- `requestBaseStateOverride` turning a panel off on the Thor (the device-state layouts are LineageOS's own), and
  whether a disabled display's digitiser is already ignored without hwd's grab.
- Per-display brightness really being independent per panel (S5's project needed a module to decouple them on an
  older LineageOS).
- Force landscape's rotation choice (the top panel is portrait-native: `ROTATION_90` unless already landscape).
- The menu's look on the panel itself (host previews only, above), and the system palette's real colors.
- The time from the key press to the menu's first frame, on either path (the binder calls `Front` keeps off it are
  measured on the host only).
- A language change while the menu is open, and `ACTION_LOCALE_CHANGED` reaching the strip; a native speaker's
  review of each translation (they are machine-made); high contrast text's look on the panel.
- The lifecycle on the device: a process killed in the background and the hub coming back where it was; a font
  size, display size, language or night mode change with the menu or the hub open, handled in place; a panel
  turned off, or a TV unplugged, under an open menu.
- TalkBack and Switch Access on the Thor (above), and the system font size's effect on the real panel.
- The icon cache's real saving (`dumpsys meminfo` with the Apps tab open, before and after) and onDraw's time on
  the Thor (`gfxinfo`).
- Dock mode end to end (needs agent 5's state, a TV, and SECONDARY_HOME from the launcher); that
  `startActivityFromRecents` with a launch display moves the task to the TV.
- Recording: that the auto-mirror display mirrors the game's display (the hidden setter) and the encoder takes the
  panel's sizes; the file in Movies/ThorMenu.
- Deep sleep: the SELinux rule above, and Doze's effect on the Thor's sleep.
- Stock details only reviews give: "Standard layout" = `nintendo`; per-screen volume; the long-press time.
- Round 6: a USB or Bluetooth keyboard, mouse, touchpad and controller on the menu's screen; each controller's Guide
  button as `KEYCODE_BUTTON_MODE` from an external device; the hand pointer; Extra dim's look on each panel, its
  strength's direction, Auto following the system's slider, and the flicker to a camera ("Input", "Extra dim").
- Round 8: the strip restyled on a real wallpaper colour change; the strip following a device state swap and a game
  moved between panels; Auto applied again when the top panel is turned off; MenuActivity stopped by Home with the
  menu open (the menu then closed, its question disarmed).
