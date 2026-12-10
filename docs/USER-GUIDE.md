# HypnOS user guide

How to play with HypnOS on the AYN Thor: the first start, Home on the top screen, the bottom screen, the Thor menu,
HypnOS settings, safe mode, every button, and what to do when something goes wrong.

> [!IMPORTANT]
> **HypnOS has not run on a real AYN Thor yet.** This guide says what HypnOS is made to do. The pictures are drawn on
> a PC by HypnOS's own drawing code, with made-up games and art. They are not photos of a Thor.

**Contents:** [First start](#first-start) · [Home on the top screen](#home-on-the-top-screen) ·
[The bottom screen](#the-bottom-screen) · [The Thor menu](#the-thor-menu) · [HypnOS settings](#hypnos-settings) ·
[Safe mode](#safe-mode) · [Buttons cheat sheet](#buttons-cheat-sheet) · [Troubleshooting](#troubleshooting)

## The two screens and the buttons, in short

- The **top screen** is where your games live and play. Home shows your games there.
- The **bottom screen** has touch, your apps, search, what is running, notifications and quick settings.
- The **Thor button** sits under the bottom screen. Tap it to open the Thor menu over anything, even a game.
  Hold it for 2 seconds to turn the bottom screen off, and again to turn it back on.
- The pad's **Home** button always takes you back to Home. Your game keeps running behind it.
- The **Select** button moves the pad from one screen to the other.

## First start

The first time HypnOS starts, Home comes up and a few short pages open over it on the top screen. Four steps, then
you are done:

1. **Language.** Pick your language. A sets it and goes on.
2. **Wi-Fi.** Turn Wi-Fi on and pick a network. An open network joins at once. For a network with a password,
   Android's own Wi-Fi panel opens so you can type it.
3. **Time zone.** Choose to set the time from the network, and pick your city.
4. **Games storage.** Choose where your games go. With an SD card, HypnOS can make the `roms` folder on it for you.
   A card that can't be read can be erased and formatted: you press A twice to be sure. You can also keep your games
   on the internal storage.

Then **You're set**: you can pick a game or app to **open at startup**, **show the button guide**, or **start playing**.

<p align="center">
  <img src="readme/guide/firstrun-language.webp" width="49%" alt="First start: the Language page, with English (United States) ticked">
  <img src="readme/guide/firstrun-done.webp" width="49%" alt="First start: You're set, with Open at startup, Show the button guide and Start playing">
</p>

- **Y** skips a page and changes nothing. Once the page's job is done the button says **Next**, and on the last page
  **Finish**.
- **B** goes back a page.
- Touch, a keyboard and a mouse work too.
- If you press Home during the pages, they close and come back at the next start. After three starts without
  finishing, they stop asking.
- You can set up Wi-Fi later from the Thor menu, and anything else from HypnOS settings or Android settings.

## Home on the top screen

<p align="center">
  <img src="readme/guide/home.webp" width="900" alt="Home: the tabs along the top, the focused game's name and Resume button, and a row of box art">
</p>

### Shelves (the tabs)

Along the top is a row of tabs, one for each shelf. **L1** and **R1** move to the tab before and after.

- **Jump back in**: the ten games you played last.
- **Favourites**: shown once you have some.
- **Recently added**: the ten newest games, for a week after new games arrive.
- **Your collections**, if you made some.
- **One tab per system** that has games.
- **Dock**: apps you pinned, such as Settings, Files or RetroArch.

The focused game grows, its name and system show above it, and its picture fills the screen behind.

- **Left and right** move along the row. Hold them to go faster.
- **L2 and R2** jump a whole screen of games.
- **Up and down** jump to the next letter in a long system shelf.
- **A** plays the game (or resumes it, or opens an app).
- The line at the bottom always names the buttons that work right now.

If you have no games yet, Home says where to put them and which games folder it uses. Copy your games into the
`roms` folder, one folder per system, then press **A** to rescan. New games are also found by themselves when you
come back to Home.

### The game page

Press **X** on a game to open its page. It shows the cover, how long you played and when you played it last, and a
row of buttons:

<p align="center">
  <img src="readme/guide/game-page.webp" width="900" alt="A game's page: its cover, play time, last played, and the Play, Favourite, Performance and Emulator buttons">
</p>

- **Play** (or **Resume**).
- **Favourite** or **Unfavourite**. Y does this from anywhere on the page.
- **Performance**: Default, Power saving, Balanced, High or Max. This belongs to the emulator, so it holds for
  every game that emulator starts. It is the same setting the Thor menu changes while the game plays.
- **Emulator**: shown when more than one installed app can play this system. A picks the next one, for this game only.
- **Collections**: add the game to your own shelves.
- **Hide**: takes the game off every shelf and out of search. Bring hidden games back from the options with
  **Show hidden games**.

**B** goes back to the row.

If a game does not start, Home says why in a few words, for example "No emulator for Dreamcast" or "The game's file
is gone". When the emulator is missing, **A Set up** opens its page in your app store.

### Favourites

Press **Y** on any game to make it a favourite, and again to undo it. Favourites get a star and their own tab.

### Sort and filter (L3)

On a shelf of games, press **L3** to sort and filter it:

<p align="center">
  <img src="readme/guide/sort-filter.webp" width="900" alt="Sort and filter over a system's shelf: Name, Recently played, Most played, Recently added, Favourites only">
</p>

- Sort by **name**, **recently played**, **most played** or **recently added**, and by **system** on a shelf with
  several systems.
- **Favourites only** shows just your favourites.
- On a shelf with several systems, **Show** steps through them one at a time, then back to all.

Each shelf remembers its own choice, even after a restart.

### Collections

Collections are your own shelves, such as "Couch co-op" or "RPGs to finish".

- To add a game: open its page (X), go to **Collections**, and tick a collection with **A**. **New collection**
  makes one with the game already in it.
- Each collection gets its own tab.
- To rename, move or delete one: **Start**, then **Collections**. Deleting a collection keeps its games in your library.

<p align="center">
  <img src="readme/guide/collection-add.webp" width="900" alt="Add to a collection over a game's page: Couch co-op ticked, RPGs to finish, New collection">
</p>

### R3: back to your game

Press **R3** anywhere on Home. If a game is running, you go straight back to it. If not, the game you played last
starts again. The **Home** button and **B** also take you back to a running game.

### Options (Start)

Press **Start** for the options:

<p align="center">
  <img src="readme/guide/options.webp" width="900" alt="Home's options: Rescan games, Sort and filter, Collections, Game backdrops, Screen care, Backup and restore, HypnOS settings, Android settings">
</p>

- **Rescan games**: read the games folder again.
- **Sort and filter** for the shelf you are on, and **Collections**.
- **Game backdrops**: On or Off, the game's picture behind Home.
- **Screen care**: On or Off. With it on, the bars on an idle Home drift a few pixels now and then, and Home dims after
  two minutes without input, so nothing sits still on the screen for hours. Any button wakes it. That first press
  only wakes it and does nothing else.
- **Show hidden games**, while some are hidden.
- **Backup and restore**, **HypnOS settings** and **Android settings**.

### Backup and restore

HypnOS can save your favourites, play times, collections, hidden games, sort choices and settings, including the
Thor menu's, to one file: `HypnOS-backup.json`. It goes in your games folder, or in Download if there is no games folder.

<p align="center">
  <img src="readme/guide/backup.webp" width="900" alt="Backup and restore: the folder, the last backup's date, Back up now, Restore and add, Restore and replace">
</p>

**Start**, then **Backup and restore**:

- **Back up now** writes the file and says where.
- **Restore and add** puts the backup's favourites, play times and collections together with what you have now.
- **Restore and replace** replaces what HypnOS keeps now with the backup.

Before a restore, HypnOS shows the backup's date and asks first. A file from a newer HypnOS, or a damaged file, is
refused and nothing changes. Keep a copy of the file on a computer before you reflash or reset the Thor.

## The bottom screen

<p align="center">
  <img src="readme/guide/bottom-apps.webp" width="49%" alt="The bottom screen's Apps tab: the status row with the player and the bell, the search, and a grid of apps">
  <img src="readme/guide/bottom-running.webp" width="49%" alt="The Running tab: the game now playing as a large card with Resume, and the other apps under it">
</p>

### The tabs

At the top is a status row with the time, the music player when something plays, the bell, and the Wi-Fi and battery
button. Under it are two tabs, **Apps** and **Running**. **L1** and **R1** switch between them.

- **Apps**: every app in a grid. **L2** and **R2** page it. **A** opens an app. **X** pins it to the Dock tab on the
  top screen, or takes it off.
- **Search**: press **Y**, or tap the search bar, and type. Games are listed first, then apps. A game you pick starts
  on the top screen.
- **Running**: what you have open. The newest is a large card ("Now playing" for your game). **A** goes back to it,
  **X** closes the one you are on, and **Start** closes all.
- **Select** hands the pad to the top screen's games.

### Notifications (L3)

Press **L3** from anywhere on the bottom screen, or pick the bell, to see your notifications. The bell shows how many
there are.

<p align="center">
  <img src="readme/guide/notifications.webp" width="49%" alt="Notifications: a list with the app, title, text and time; Open, Dismiss, Clear all">
  <img src="readme/guide/quick-settings.webp" width="49%" alt="Quick settings: Wi-Fi, Bluetooth, Airplane mode, Auto-rotate, brightness and volume sliders, Quiet while playing, Notifications">
</p>

- **A** opens one on the top screen.
- **X** dismisses it.
- **Y** clears them all.
- **B** closes the list. You can also swipe a notification away.

If the list says **Notifications are hidden**, pick **Allow** to let HypnOS read them.

### Quick settings (R3)

Press **R3** from anywhere on the bottom screen, or pick the Wi-Fi and battery button:

- **Wi-Fi**, **Bluetooth**, **Airplane mode** and **Auto-rotate** (only if the screen can turn) as switches.
- **Brightness** and **Volume** sliders. Left and right move them.
- **Quiet while playing**, on by default. While a game is in front, no notification pops up on the bottom screen,
  and Do Not Disturb is on. It goes off by itself when you leave the game. It never changes a Do Not Disturb you
  turned on yourself.
- **Notifications** opens the list.

Inside the sheet, L3 and R3 switch between notifications and quick settings. If Android refuses a switch, its
Settings page opens on the top screen instead.

### The media player

While music or a video plays, or for 10 minutes after you pause it, the status row shows what is playing, with
**Previous**, **Play/Pause** and **Next**. Press **Up** from the tabs to reach the row, then left and right along it.

### Open at startup

You can have one app or game open by itself each time the Thor starts. Long-press it (or press **Start** on it), then
turn on **Open at startup**. Only one can be chosen: picking another replaces the first.

<p align="center">
  <img src="readme/guide/open-at-startup.webp" width="49%" alt="An app's options: Open, Take off dock, Open at startup switched on, App info">
</p>

At startup, Home says "Opening ... Hold B to stay on Home" and waits 3 seconds. Hold **B** to stay on Home this time.
You can also pick it on the last page of the first start.

### Gestures across the two screens

Every gesture starts in a thin strip at a screen's edge, so the middle of a screen is left to your game.

| Touch | Pad (hold Thor) | What it does |
|---|---|---|
| Pull an app from the hinge edge, then throw it back over the hinge | Thor + D-pad Up or Down | moves the app to the other screen |
| Pull an app from the hinge edge, then flick it away | Thor + L1 | minimizes it to the tray |
| Swipe in from the left or right edge of the bottom screen | Thor + R1 | opens the tray of minimized apps |
| Two fingers pulled from the hinge edge | Thor + D-pad Left | swaps the two screens' apps |
| Pull, then flick sideways (with a TV connected) | Thor + D-pad Right | sends the app to the TV |

In the tray, tap an app to bring it back, drag it up over the hinge to open it on the other screen, or flick it down
to close it. With the pad, hold Thor and press R1 to step through the tray, then let go of Thor to bring that app
back. While Thor is held, your game never sees the buttons.

## The Thor menu

### Opening it

**Tap the Thor button** to open the menu over whatever is running. It opens on the bottom screen, or on the top
screen when the bottom one is off. Your game keeps running. Tap Thor again, or press **B**, to go back to your game.

At the top is a line with the battery, **how long it will last** at the current use, CPU, GPU, memory, fan and power
use. Under it are three tabs: **Quick**, **Apps** and **Device**. **L1** and **R1** switch tabs, and **L2** and **R2**
move a page. At the bottom is a bar with **Resume**, **Home**, **Screenshot** (Y) and **Close game** (X).

<p align="center">
  <img src="readme/guide/menu-quick.webp" width="49%" alt="The Thor menu's Quick tab: Performance, both brightnesses, Fan, Volume, Screens; Resume, Home, Screenshot, Close game">
  <img src="readme/guide/menu-save.webp" width="49%" alt="Further down the Quick tab: Screen recording, In-game display, Do not disturb, Extra dim, Extra dim strength, Save for this game: Saved">
</p>

- **Up and down** move between rows. **Left and right** change a row. **A** changes a choice or runs an action.
- **Close game** asks once: press it again within 3 seconds. Unsaved progress is lost.
- **Home** takes you to Home and the game keeps running behind it.
- A greyed-out row says why under its name, for example "Top screen is off".

### Quick tab

What you change in the middle of a game:

- **Performance**: Power saving, Balanced, High or Max. More speed uses more battery and fan.
- **Top screen brightness** and **Bottom screen brightness**.
- **Fan**: Quiet, Auto, Strong or Max.
- **Volume**.
- **Screens**: Both screens, Top screen only or Bottom screen only, and TV only when docked.
- **Screen recording**: Start, then the time and Stop. Video only, no sound, saved to `Movies/ThorMenu`.
- **In-game display**: the strip on the top screen (below).
- **Do not disturb**: Off, On or Auto. Auto turns it on whenever a game is in front. Notifications stay silent and
  don't pop up, but your game's sound and alarms still play.
- **Extra dim**: Off, On or Auto, and **Extra dim strength**. This makes the screens darker than the lowest
  brightness. If you see flicker at low brightness, keep the brightness higher and use Extra dim instead. Auto turns
  it on when the brightness is low.
- **Save for this game** (below).

### Per-game profiles: Save for this game

Set up a game the way you like it, then press **Save for this game** at the end of the Quick tab. HypnOS keeps
performance, fan, frame rate, Extra dim, the in-game display and your button remaps for that game.

- Each time the game comes to the front, its settings come back. When you leave it, your own settings come back.
- While a profile is in use, a **Game profile** tag shows at the top of the menu, and the rows you change are saved
  to that game's profile.
- To change or delete a profile, go to **HypnOS settings > Game profiles**.
- The row is greyed out when no game is running behind the menu.

### The in-game strip

The **In-game display** row puts a small strip in the top right corner of the top screen while you play:

- **Off** (the default).
- **Battery and time**.
- **Full**: frame rate, temperature, battery, time left on the battery, and the time.

<p align="center">
  <img src="readme/guide/strip.webp" width="600" alt="The in-game strip: battery and time, then Full with frame rate, temperature, battery and time">
</p>

The strip never takes your touches or buttons: they go to the game under it. If the frame rate can't be read, the
strip leaves it out.

### Battery time left

The menu's top line, and the strip in Full, show how long the battery will last at the current use, such as
"3 h 5 min left". It is not shown while the Thor is plugged in, or when HypnOS can't make a good guess.

### Apps tab

Every app that is open, and which screen it is on. **A** goes to it. **X** closes it (press X again to be sure). The
game itself is closed with Close game. **Close all other apps** frees memory and keeps your game running.

### Device tab

What you set once, in groups:

<p align="center">
  <img src="readme/guide/menu-device.webp" width="49%" alt="The Device tab: Display (Refresh rate, Force landscape) and Power (Charge bypass, Charge limit 80%, Deep sleep)">
</p>

- **Controller**: **Face buttons** (A at the bottom, or A on the right), **Triggers (L2/R2)** (Analog, Digital or
  Both), **Controller plays on** (which screen the buttons act on), **Stick lights** and their brightness,
  **Vibration**, **Lock controller**, and **More controller settings**.
- **Display**: **Refresh rate (top screen)** (higher is smoother and uses more battery) and **Force landscape**, for
  apps that insist on portrait.
- **Power**: **Charge bypass** (when plugged in, the charger runs the Thor and the battery rests), **Charge limit**
  (Off, 80, 85 or 90%, kinder to a battery that stays plugged in; shown only where the charger allows it), and
  **Deep sleep** (off by default and marked risky: messages and downloads wait until the Thor wakes).
- **Connections**: **Wi-Fi**, **Bluetooth**, **USB** (Charging only or File transfer).
- **System**: **Close background apps**, **HypnOS settings**, and **All settings** (Android's Settings).

## HypnOS settings

HypnOS's own settings open on the bottom screen. Get there from the Thor menu (**Device > HypnOS settings**) or from
Home (**Start > HypnOS settings**). **A** opens a page, **B** goes back, and from the list B closes.

<p align="center">
  <img src="readme/guide/hub.webp" width="49%" alt="HypnOS settings: Library, Emulators, Controller, Game profiles, Screens and dock, Updates">
  <img src="readme/guide/hub-help.webp" width="49%" alt="Help: the button guide At Home, a drawing of the pad with what each button does">
</p>

- **Library**: the games folder, Rescan games, Game backdrops, and how many games have no box art.
- **Emulators**: which app starts each system, and whether it is installed.
- **Controller**: back buttons, Swap A/B and X/Y, D-pad and left stick, **Remap a button**, stick dead zone and
  response, invert sticks, trigger point, **Hold Home to go Home**, **Mouse mode**, and **Reset controller
  settings**. Home and Thor can never be remapped, so there is always a way out.
- **Game profiles**: each game you saved, with its Performance, Fan, Frame rate, Extra dim, In-game display and
  Button remaps. "Not set" means your own setting is used. **Delete profile** asks once.
- **Screens and dock**: show or hide the top screen's navigation bar (after a restart), and the screens now.
- **Updates**: this build, how to update, and **Back up HypnOS** / **Restore HypnOS**.
- **Help**: the button guide. **L1** and **R1** switch between **At Home**, **In a game** and **In the Thor menu**.
- **About**: version, edition, Android, memory and storage.

**To remap a button:** pick **Remap a button**, press the button to change, then press the button whose job it should
have. Press the same button twice to give it back its own job. Wait 8 seconds to cancel.

<p align="center">
  <img src="readme/guide/hub-profiles.webp" width="49%" alt="Game profiles: one game's Performance Max, Fan Max, Frame rate 120 Hz, Extra dim Off, In-game display Full">
  <img src="readme/guide/hub-backup.webp" width="49%" alt="Updates: the steps to update, and Back up HypnOS, Restore HypnOS">
</p>

### Back up and Restore

**Updates > Back up HypnOS** saves the same `HypnOS-backup.json` as Home's Back up now. **Restore HypnOS** asks once,
then puts back what the file holds. Settings the file doesn't name stay as they are. The row then says **Done** or
**Didn't work**. If it didn't work, use **Start > Backup and restore** on Home instead.

## Safe mode

If Home or the Thor menu crashes twice within a minute, it starts again in **safe mode** so the Thor stays usable.
Only the essentials run and some extras are off: window gestures, Open at startup, game backdrops, stick lights,
sorting, collections, notifications on the bottom screen, per-game profiles, the in-game strip and Extra dim.

<p align="center">
  <img src="readme/guide/safe-mode.webp" width="900" alt="Home in safe mode: a notice says Safe mode, restarted after a problem: some extras are off">
</p>

- A **Safe mode** notice shows on Home, on the bottom screen and at the top of the Thor menu.
- **Back up now** still works in safe mode. Restoring is off.
- To leave: on Home press **Start** and pick **Restart normally**, the first row. It is also the first row of the
  bottom screen's quick settings. The Thor menu's safe mode lasts until the Thor restarts.

If safe mode keeps coming back, back up first, then ask for help with a bug report.

## Buttons cheat sheet

### Home (top screen)

| Pad | Keyboard | Does |
|---|---|---|
| D-pad, left stick | arrows, Tab | move along the row (held: faster) |
| Up, Down | | next letter, in a long system shelf |
| L1, R1 | Ctrl+Shift+Tab, Ctrl+Tab | tab before, next tab |
| L2, R2 | Page Up, Page Down | a screen of games back or on |
| A | Enter, Space | play, resume, open |
| B | Esc | back; at Home, back to the running game |
| X | Shift+F10 | the game's page |
| Y | Ctrl+D | favourite |
| Start | Menu key | options |
| Select | F6 | the bottom screen |
| L3 | Ctrl+S | sort and filter this shelf |
| R3 | Ctrl+R | back to your game, or the game played last |
| | a letter or digit | jump to a game |
| | Home, End | first, last |

A mouse clicks and scrolls, and a right click opens a game's page. A long press on a game does the same by touch.

### Bottom screen

| Pad | Keyboard | Does |
|---|---|---|
| L1, R1 | Ctrl+Shift+Tab, Ctrl+Tab | Apps or Running |
| L2, R2 | Page Up, Page Down | page the grid |
| A | Enter, Space | open, resume |
| B | Esc | back, close a sheet or the search |
| X | Shift+F10 | pin an app to the dock; on Running, close |
| Y | Ctrl+F, or start typing | search |
| Start | Menu key | an item's options; on Running, close all |
| Select | F6 | the top screen |
| L3 | | notifications |
| R3 | | quick settings |
| Up from the tabs | | the status row: player, bell, quick settings |

### The Thor menu and HypnOS settings

| Pad | Keyboard | Does |
|---|---|---|
| Thor (tap) | | open or close the menu |
| Thor (hold 2 s) | | bottom screen off or on |
| Up, Down | arrows, Tab | move |
| Left, Right | arrows | change a row |
| A | Enter, Space | change, run |
| B | Esc | back to the game; in settings, back one level |
| L1, R1 | Ctrl+Shift+Tab, Ctrl+Tab | tab before, next tab |
| L2, R2 | Page Up, Page Down | a page of rows |
| X | Delete (on an app's row) | close game, or close an app on the Apps tab (asks once) |
| Y | | screenshot |
| | Home, End | first, last row |

Another controller's Guide (or Home, or PS) button opens the menu like the Thor button does.

### Everywhere

| Button | Does |
|---|---|
| Home | Home; at Home, back to your game. Hold: the app before |
| Thor + L1, R1, D-pad | window gestures (above) |
| Power | sleep. Waking returns to your game |

In a game, every other button is the game's. HypnOS never takes Start or Select in a game.

## Troubleshooting

**My games don't show up.**
Put them in the `roms` folder on the SD card or the internal storage, one folder per system. Then press **A** on Home
(Rescan), or **Start > Rescan games**. If Home says "No access to the games", pick **Allow**.

**A game won't start.**
Read the short message on Home. "No emulator for ..." means the emulator is missing: press **A** on **Set up**. Check
which app plays each system in **HypnOS settings > Emulators**, and pick another one on the game's page under
**Emulator**.

**How do I get back to my game?**
Press **Home** or **R3** on Home, **B** on Home, or tap the Thor button and pick **Resume**.

**The buttons do nothing.**
**Lock controller** may be on. Open the Thor menu, go to **Device**, and touch the **Lock controller** switch to unlock.

**I keep leaving my game by accident with Home.**
Turn on **HypnOS settings > Controller > Hold Home to go Home**. A short press of Home then does nothing.

**A and B are the wrong way round.**
Thor menu, **Device > Face buttons**, or **HypnOS settings > Controller > Swap A/B and X/Y**.

**The bottom screen went dark.**
You probably held the Thor button for 2 seconds. Hold it again. Or check **Screens** in the Thor menu.

**I see flicker at low brightness.**
Raise the brightness and turn on **Extra dim** in the Thor menu's Quick tab.

**Notifications pop up while I play.**
Turn on **Quiet while playing** in the bottom screen's quick settings (R3), or set **Do not disturb** to **Auto** in
the Thor menu.

**I don't see Charge limit.**
It only appears where the Thor's charger allows it.

**My game profile isn't used.**
Check **HypnOS settings > Game profiles**. A profile belongs to the app that plays the game, so an emulator's profile
holds for every game it starts.

**It says Safe mode.**
Something crashed twice. Pick **Restart normally** from Home's options. See [Safe mode](#safe-mode).

**I'm going to reset or reflash the Thor.**
Back up first (**Start > Backup and restore > Back up now**), and copy `HypnOS-backup.json` to a computer.
