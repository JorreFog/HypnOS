<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/readme/hero-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/readme/hero-light.svg">
    <img alt="HypnOS: the gaming LineageOS for the AYN Thor" src="docs/readme/hero-dark.svg" width="100%">
  </picture>
</p>

<p align="center">
  <img alt="LineageOS 24.0, Android 17, AYN Thor, status: host-tested, not yet run on a Thor, MIT license" src="docs/readme/badges.svg" width="760">
</p>

<p align="center">
  <a href="#see-it-move"><b>See it move</b></a> ·
  <a href="#features"><b>Features</b></a> ·
  <a href="#status"><b>Status</b></a> ·
  <a href="#build-it"><b>Build it</b></a> ·
  <a href="#how-it-is-tested"><b>Testing</b></a> ·
  <a href="#documentation"><b>Docs</b></a>
</p>

**HypnOS** is a gaming build of LineageOS 24.0 (Android 17) for the **AYN Thor**, the dual-screen clamshell
handheld. It keeps Android and its apps, and replaces the parts a player touches: a launcher made for two screens,
a menu behind the Thor button that works over any game, gestures that carry windows across the hinge, a first run
that ends at your games, and a system trimmed so the game gets the memory. Everything is reachable with the pad
alone, in the dark Material 3 Expressive look of its logo.

> [!IMPORTANT]
> **HypnOS has not run on a real AYN Thor yet.** It is built and tested on a PC, with large host test suites
> and renders of the real drawing code. Read [Status](#status) before you flash anything.

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## Two screens, one handheld

<p align="center">
  <img src="docs/readme/thor-mockup.png" width="900" alt="An AYN Thor drawn open: the top screen shows HypnOS's Home with a carousel of made-up games, the bottom screen shows the apps grid">
</p>

The Thor's top screen is where games live and play; the bottom screen, which has touch, is where apps, search and
the running list live. HypnOS gives each screen its own job instead of mirroring a phone launcher onto both.

<table>
<tr>
<td width="50%" valign="top">
<img src="docs/readme/icon-home.svg" width="44" align="left" alt="">
<b>A console-style Home</b><br>
A spotlight carousel of your games with box art, a page per game, Recently added and pinned apps, all driven by the pad.
</td>
<td width="50%" valign="top">
<img src="docs/readme/icon-menu.svg" width="44" align="left" alt="">
<b>The Thor button, finally useful</b><br>
One press opens a menu over the running game: screens, brightness, performance, fan, Wi-Fi, back to play.
</td>
</tr>
<tr>
<td valign="top">
<img src="docs/readme/icon-gestures.svg" width="44" align="left" alt="">
<b>Windows that cross the hinge</b><br>
Pull an app from the hinge edge and throw it to the other screen, minimize it to a tray, or swap the two screens.
</td>
<td valign="top">
<img src="docs/readme/icon-perf.svg" width="44" align="left" alt="">
<b>Lean by design</b><br>
lz4 zram, earlier low-memory kills, a cap on cached apps, no blur, and lite or full editions with or without Google.
</td>
</tr>
<tr>
<td valign="top">
<img src="docs/readme/icon-languages.svg" width="44" align="left" alt="">
<b>For everyone who plays</b><br>
English plus 12 translations, right-to-left layouts, TalkBack labels, large fonts and high-contrast text.
</td>
<td valign="top">
<img src="docs/readme/icon-input.svg" width="44" align="left" alt="">
<b>Pad first, not pad only</b><br>
The built-in pad, a keyboard, a mouse or touchpad, other controllers and touch all work, with hints that follow.
</td>
</tr>
</table>

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## See it move

These clips are rendered on a PC from HypnOS's real drawing code (the launcher's and the Thor menu's views, run
against host stand-ins for Android's canvas). The games, systems, box art and in-game scenes in them are all
**made up** for this page: procedurally drawn covers and backgrounds with fictional titles such as *Nebula Drift*
and *Moss Knight*.

### Home on the top screen

<p align="center">
  <img src="docs/readme/home.webp" width="960" alt="HypnOS Home: the carousel moves across made-up games, switches tabs with L1 and R1, opens a game's page and its pills, and goes back">
</p>

The carousel steps through the library, the tab strip changes shelf with L1 and R1, and X opens a game's page:
its play time, cover and pills for Play, Favourite, Performance, Emulator and Hide.

<table>
<tr>
<td width="50%" valign="top" align="center">
<img src="docs/readme/bottom.webp" width="100%" alt="The bottom screen: the apps grid, a search that finds games first as letters are typed, and the Running list where an app is closed"><br>
<b>The bottom screen</b><br>
<sub>Apps, a search that finds games before apps as you type, and Running, where an app is closed with X.</sub>
</td>
<td width="50%" valign="top" align="center">
<img src="docs/readme/thor-menu.webp" width="100%" alt="The Thor menu on the bottom screen over a running made-up game; the in-game strip on the top screen changes from off to battery and time to full"><br>
<b>The Thor menu and the in-game strip</b><br>
<sub>The menu opens over a game; its In-game display row turns the strip on the top screen to Battery and time, then Full, then Off.</sub>
</td>
</tr>
<tr>
<td width="50%" valign="top" align="center">
<img src="docs/readme/gestures.webp" width="100%" alt="Window gestures across the two screens: an app is pulled from the hinge edge and thrown to the other screen, then minimized into the tray"><br>
<b>Gestures across the hinge</b><br>
<sub>An app lifts off its screen as a card, flies through the hinge to the other screen, and drops into the tray.</sub>
</td>
<td width="50%" valign="top" align="center">
<img src="docs/readme/first-run.webp" width="100%" alt="First run: choosing a language, joining Wi-Fi and picking a time zone"><br>
<b>First run</b><br>
<sub>Language, Wi-Fi, time zone and where your games are, then you're set. Pad, touch or keyboard.</sub>
<br><br>
<img src="docs/readme/languages-input-care.webp" width="100%" alt="Home in Arabic with the layout mirrored, Home driven by keyboard and mouse, and screen care dimming an idle Home"><br>
<b>Languages, input and screen care</b><br>
<sub>Arabic mirrors the whole layout; the hints follow a keyboard and step aside for a mouse; an idle Home drifts and dims.</sub>
</td>
</tr>
</table>

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## Features

<img src="docs/readme/icon-home.svg" width="56" align="right" alt="">

### Home, on the top screen

- A spotlight carousel: the focused game grows, its system and title sit above it, the background takes its art.
- Tabs along the top for every shelf, stepped with **L1** and **R1**, with Recently added and favourites.
- **A page per game** (X): cover, play time, last played, and pills for Play, Favourite, Performance, Emulator and Hide.
- An options sheet on Start, a Dock tab of pinned apps, and a hint bar that always names the buttons that work now.
- HypnOS is its own Home from the first boot: no phone launcher to get past, no navigation bar on the game screen.

More: [launcher.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/launcher.md), [home-boot.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/home-boot.md),
[android/launcher](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/android/launcher/README.md)

<img src="docs/readme/icon-bottom.svg" width="56" align="right" alt="">

### The bottom screen

- **Apps**: every app in a grid sized for the 3.92" touch panel, paged with L2 and R2.
- **Search**: games are listed before apps as you type.
- **Running**: the newest task as a large card ("Now playing" for the game), the others under it; A resumes, X closes.

<img src="docs/readme/icon-menu.svg" width="56" align="right" alt="">

### The Thor menu and the in-game strip

The Thor button (`KEY_F24`, under the bottom screen): a **tap** opens the menu over whatever is running, a
**2 s hold** turns the bottom screen off or on.

- **Quick**, **Apps** and **Device** tabs: screens (both, top only, bottom only, dock), brightness per screen,
  volume, performance mode, fan, Extra dim against flicker at low brightness, Wi-Fi, Bluetooth, screen recording,
  frame rate of the top panel, stick lights and more.
- A bar of **Resume**, **Home**, **Screenshot** and **Close game** (asks once).
- The **in-game strip**: a thin pill in the top right corner of the top screen, Off, Battery and time, or Full
  (frame rate, temperature, battery, time).
- The **HypnOS settings** hub: the controller page with remapping, and the button guide.
- Per-game performance profiles applied by the `hypnos-hwd` hardware daemon.

More: [thormenu.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/thormenu.md), [hud.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/hud.md),
[settings.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/settings.md), [gaming.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/gaming.md)

<img src="docs/readme/icon-gestures.svg" width="56" align="right" alt="">

### Gestures across the two screens

| Touch | Pad (Thor held) | Does |
|---|---|---|
| Pull from the hinge edge, throw it back over the hinge | Thor + D-pad Up / Down | move the app to the other screen |
| Pull from the hinge edge, flick it away | Thor + L1 | minimize it to the tray |
| Swipe in from a side edge of the bottom screen | Thor + R1 | the tray of minimized apps, alt-tab style |
| Two fingers pulled from the hinge edge | Thor + D-pad Left | swap the two screens' apps |
| Pull, then flick sideways (TV connected) | Thor + D-pad Right | send the app to the TV |

Every touch gesture starts in a thin strip at a screen edge, so nothing in the middle of a screen is watched, and a
game never sees half a chord. More: [gestures.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/gestures.md)

<img src="docs/readme/icon-firstrun.svg" width="56" align="right" alt="">

### First run

Four steps and you are home: **language**, **Wi-Fi**, **time zone** and **where your games are**, then *You're set*.
Each step can be skipped with Y; Wi-Fi can be set up later from the Thor menu. More: [firstrun.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/firstrun.md)

<img src="docs/readme/icon-care.svg" width="56" align="right" alt="">

### Screen care

An idle Home moves its bars by at most 4 px on a slow orbit and dims after two minutes without input, so nothing
sits still on the panel for hours. Extra dim in the Thor menu helps eyes that see flicker at low brightness.

<img src="docs/readme/icon-languages.svg" width="56" align="right" alt="">

### Accessibility and languages

- English plus **12 translations**: German, Spanish, French, Italian, Brazilian Portuguese, Simplified Chinese,
  Russian, Polish, Turkish, Japanese, Korean and Arabic. They are machine-made and wait for native speakers' review.
- **Right to left**: in Arabic the launcher and the menu mirror, hints and all.
- **TalkBack** and Switch Access descriptions for what is on screen; layouts that hold at large font sizes; high-contrast text.

<img src="docs/readme/icon-input.svg" width="56" align="right" alt="">

### Pad, keyboard, mouse, other controllers

The Thor's own pad reaches every place. A keyboard gets the keys you would expect (arrows, Tab, Enter, Esc, Page Up
and Down, Ctrl+Tab, a first letter to jump to a game), a mouse or touchpad clicks, scrolls and right-clicks, Xbox,
PlayStation and Switch-layout controllers do what the Thor's pad does, and touch works on both screens. The hint
bar names the keys of whatever you used last.

<img src="docs/readme/icon-perf.svg" width="56" align="right" alt="">

### Performance and lean memory

- zram with **lz4**, lmkd tuned to kill cached apps earlier, **at most 32 cached processes**, the launcher and the
  Thor menu compiled ahead of time with `speed`, pinned files, **no blur**; each one a switch you can turn back.
- Emulators' child processes are left alone, and performance profiles (power saving to max) keep the vendor's floors.
- **Lite** (no Google, the default) and **full** (Google apps) editions, with optional extra stripping.
- Emulators chosen at build time: `core` (RetroArch, the default), `all` or `none`.
- The views are checked against a frame budget of a quarter of a 120 Hz frame on the PC. On the host, a frame of
  the bottom screen's Apps grid with 400 apps takes 0.068 ms of CPU at p99, and searching 5000 games for a typed
  letter 0.638 ms. *These are host numbers on a PC, not device frame times.*

More: [perf.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/perf.md), [strip.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/strip.md),
[ram-budget.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/ram-budget.md) (estimates, not measurements)

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## The hardware

<img src="docs/readme/icon-device.svg" width="56" align="right" alt="">

| | AYN Thor |
|---|---|
| SoC | Qualcomm Snapdragon 8 Gen 2 (SM8550) |
| Top screen | 6", 1920 x 1080, up to 120 Hz, touch (display 0: games) |
| Bottom screen | 3.92", 1240 x 1080, touch (display 1: apps) |
| Controls | D-pad, A B X Y, L1 R1, analog L2 R2, two Hall sticks, Start, Select, Home, the Thor button |
| Memory | 8 to 16 GB, depending on the model |
| Out | video out to a TV or dock |
| Product | `hypnos_thor` (LineageOS 24.0, Android 17) |

## Status

<img src="docs/readme/icon-status.svg" width="56" align="right" alt="">

> [!WARNING]
> **HypnOS has not run on a real AYN Thor, and no full LineageOS build of it has been booted.** Everything here was
> written, compiled and tested on a PC.

What that means today:

- **Checked on a PC:** the launcher, the Thor menu, the in-game strip, the gestures and the first run are compiled
  and driven by host test suites against stand-ins for Android's classes; their drawing code renders the clips
  above; the product, overlays, init scripts and SELinux policy pass the validator in CI.
- **Not checked:** anything that needs the device: boot, the panels, touch, the pad driver, sound, sleep, thermals,
  the hidden framework APIs (each one listed with a fallback in its document), battery life and real frame times.
- **No device numbers.** Memory figures in [ram-budget.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/ram-budget.md) are estimates; host
  timings are for comparing versions on one PC. The stock-versus-HypnOS benchmark in
  [tools/gaming-lineage/bench](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/tools/gaming-lineage/bench/QUICKSTART.md) and the
  [release criteria](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/release-criteria.md) are ready for the first Thor, not run on one.

If you have a Thor and want to help bring it up, open an issue first.

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## Build it

<img src="docs/readme/icon-build.svg" width="56" align="right" alt="">

You need a Linux x86_64 PC (Ubuntu 22.04 or 24.04) with about **300 GB of SSD** and **32 GB of RAM**. One script
takes an empty folder to a signed, flashable build and resumes where it stopped:

```sh
git clone https://github.com/JorreFog/HypnOS.git && cd HypnOS
tools/gaming-lineage/build-rom.sh --dry-run          # print every step first
tools/gaming-lineage/build-rom.sh                    # lite edition, HypnOS launcher, RetroArch
tools/gaming-lineage/build-rom.sh --edition full     # with Google apps
```

Useful options: `--emulators core|all|none`, `--aurora-store`, `--strip-extras`, `--set HYPNOS_<SWITCH>=<value>`,
`--dir` for the tree and `--keys` for your signing keys (keep them private and backed up). `--help` lists them all.
The script never flashes: it prints the steps.

<details>
<summary><b>The same by hand</b></summary>

```sh
repo init -u https://github.com/LineageOS/android.git -b lineage-24.0 --git-lfs --no-clone-bundle
mkdir -p .repo/local_manifests
cp /path/to/HypnOS/android/manifest/hypnos.xml .repo/local_manifests/      # + hypnos-gapps.xml for the full edition
repo sync -c -j8 --force-sync --no-tags

(cd vendor/hypnos && android/system/emulators/fetch.sh)                    # the emulator APKs
(cd vendor/hypnos && tools/gaming-lineage/validate/run.sh)                 # the device-free checks

# your release keys in vendor/lineage-priv/keys (LineageOS's lineage-priv template and keys.sh)
source build/envsetup.sh
breakfast hypnos_thor
m bacon -j$(nproc)
```

</details>

The whole guide, with the editions, switches, signing and flashing: [BUILD.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/BUILD.md).

## How it is tested

Every part has a host suite that runs with a JDK 17+, Python 3, a C compiler or a POSIX shell. No device, no Android build.

| Suite | What it checks |
|---|---|
| `sh android/launcher/tests/run.sh` | the launcher's model, library and launch table, the switcher's and the drawer's rules |
| `sh android/launcher/tests/preview.sh` | the top and bottom views driven by the pad, renders, translations, input, accessibility, frame budgets |
| `sh android/launcher/tests/firstrun-test.sh` | the first run's pages, Skip and Back, pad and touch, zero allocations a frame |
| `sh android/thormenu/tests/hud-test.sh` | the in-game strip: every mode, edge cases, zero allocations a frame |
| `sh android/thormenu/tests/perf.sh` | the Thor menu's frame budget on one shared core at 120 Hz |
| `sh android/thormenu/tests/build.sh` | the Thor menu compiled against the SDK and packaged as an APK (needs `ANDROID_JAR`) |
| `sh android/system/hwd/tests/hwd-test.sh` | `hypnos-hwd`, the hardware daemon, against made-up `/sys` trees of two kernels |
| `sh android/gaming/profiles/tests/run.sh` | per-game profiles, with AddressSanitizer and UBSan where available |
| `android/homeboot/tests/test-homeboot.sh` | boot markers, the boot animation's files, the overlays against their targets |
| `tools/gaming-lineage/tests/`, `tools/gaming-lineage/bench/tests/` | the build script, the product checker, the benchmark harness |

The translations alone are thousands of checks: every string in every language, fitted into its place on screen.

**The validator**, `tools/gaming-lineage/validate/run.sh`, runs the checks every change must pass without a
LineageOS tree: Blueprint and Make syntax, system property clashes, overlays against lineage-24.0's resources (with
aapt2 compile and link), init scripts, the whole SELinux policy with every neverallow, and the host tests.
[CI](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/.github/workflows/gaming-lineage.yml) runs it on every push and pull request that touches HypnOS; CI does not
build the ROM.

## Repository layout

```
android/            HypnOS itself: vendor/hypnos in a LineageOS tree
  launcher/           the two-screen launcher (HypnosLauncher)
  thormenu/           the Thor button's menu, the in-game strip, HypnOS settings
  homeboot/           Home at boot, the boot animation, the first run
  system/             hypnos-hwd (the hardware daemon) and the emulator fetcher
  gaming/  perf/      game profiles, emulators, setup; memory and speed tuning
  product/ manifest/  the hypnos_thor product and the repo manifests
  patches/ navkeys/ branding/ cocoon/
branding/hypnos/    the logo, the lockups, the palette and the wallpaper
docs/gaming-lineage/  the design and build documents
docs/readme/        the art on this page
tools/gaming-lineage/ build-rom.sh, the validator, the benchmark harness
.github/workflows/  CI
Android.bp          the launcher's files from outside its folder (buildroot/board/thor's systems list)
```

The rest of the tree (`buildroot/`, `ui/`, `system/`, `store/`, `web/`, `rocknix/`, `Makefile`, `VERSION`, and most
of `tools/` and `docs/`) is the **older Buildroot-based BananaOS**, a small Linux gaming OS for the Anbernic RG DS
family with an early AYN Thor port. It is kept for reference; HypnOS shares one file with it, the Thor's list
of game systems (`buildroot/board/thor/systems.conf`).

## Documentation

| Document | About |
|---|---|
| [BUILD.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/BUILD.md) | building, signing and flashing |
| [structure.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/structure.md) | the map of the OS and how to move through it |
| [launcher.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/launcher.md) | Home, the bottom screen, input, languages, accessibility |
| [thormenu.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/thormenu.md) · [hud.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/hud.md) · [settings.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/settings.md) | the Thor menu, the in-game strip, HypnOS settings |
| [gestures.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/gestures.md) | window gestures and pad chords |
| [firstrun.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/firstrun.md) · [home-boot.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/home-boot.md) | the first run and Home at boot |
| [perf.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/perf.md) · [ram-budget.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/ram-budget.md) · [strip.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/strip.md) | performance, memory, the editions |
| [gaming.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/gaming.md) | emulators and per-game profiles |
| [parity.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/parity.md) · [release-criteria.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/release-criteria.md) | what stock firmware does that we must match, and how a release is judged |
| [NAMING.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/docs/gaming-lineage/NAMING.md) · [branding/hypnos](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/branding/hypnos/README.md) | the name and the logo |

## Contributing

Issues and pull requests are welcome, especially from anyone with a Thor. Before a pull request:

1. run the validator, `tools/gaming-lineage/validate/run.sh`, and the host suite of the part you changed;
2. keep the documents in `docs/gaming-lineage/` in step with the code, and say what was and was not checked;
3. translations: native speakers' corrections to the machine-made languages are especially welcome.

## License

HypnOS's own code is under the [MIT license](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/LICENSE). LineageOS, Android and the apps an image fetches keep their
own licenses; the parts this repository carries from others are listed in [THIRD_PARTY.md](https://github.com/JorreFog/HypnOS/blob/claude/keen-tesla-06awx9/THIRD_PARTY.md).

<p align="center">
  <img src="docs/readme/divider.svg" width="60%" alt=""><br>
  <sub>HypnOS is an independent project, not affiliated with AYN, Qualcomm, Google or LineageOS.</sub>
</p>
