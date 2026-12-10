# The bring-up kit: is HypnOS working on this Thor?

`tools/gaming-lineage/bringup/` checks a Thor running HypnOS over adb, area by area. It writes one plain-text report
to paste into an issue. It needs adb and a POSIX shell, nothing else. It reads and changes nothing on the device.

```sh
adb devices                                            # the Thor, authorised for USB debugging
sh tools/gaming-lineage/bringup/run.sh                 # every area; the report is ./hypnos-bringup-<date>.txt
sh tools/gaming-lineage/bringup/run.sh -s SERIAL top   # one device of several, one area
```

Each item prints one line:

| Status | Meaning |
|--------|---------|
| `PASS` | as it should be |
| `FAIL` | broken; the report's evidence says why |
| `WARN` | it works, but not as meant (a slow start, a denial, a helper missing) |
| `SKIP` | not in this build (a switch in the product makefiles left it out) |

The exit status is 0 when nothing failed, 1 when something failed, and 2 when no device answered or the options were
wrong.

The report holds the device, its build, the HypnOS edition and SELinux's mode. Then come every area's lines and the
counts. Last comes the evidence: the log lines, stacks and dumpsys excerpts behind each `FAIL` and `WARN`, at most 60
lines each. For more of a crash, run `adb root` before the kit (on a userdebug build), so it can also read the
launcher's own `files/last-crash.txt`.

## Areas

`run.sh` runs every `<area>.sh` beside it: `top`, `bottom`, `menu`, then any other. Each area's script can also run
on its own. They share `lib.sh`:

- `capture` reads a device command once per run.
- `prop` reads one property from the run's single `getprop`.
- `logcat_file` is the log, read once.
- `item` prints a result line.
- `evidence` keeps text for the report.
- `follow` prints a logged exception with its stack.

A new area adds one `<area>.sh`, one `item` per thing to check, and a recording for the tests.

An area may also be a script of its own that doesn't read `lib.sh` (`bottom.sh`, the bottom screen's). `run.sh`
calls it as it runs alone, `<area>.sh [-s SERIAL] -o <its report>`, with `ADB` as given behind one path (it adds `-s`
itself). Its `PASS`/`WARN`/`FAIL` lines are counted with the others, named by the area (`bottom.installed`), and its
report is the area's evidence. Its exit status counts too: 1 with no `FAIL` line adds `bottom.status`, 2 (it stopped:
no device, bad options) adds `bottom.run`, both failures. `tests/test-bringup.sh` checks this with a stand-in area.

### top: HypnosLauncher and home/boot (`top.sh`)

| Item | What it checks |
|------|----------------|
| `installed` | `org.hypnos.launcher` is in `/system_ext/priv-app` |
| `privileged`, `persistent` | `dumpsys package`'s flags |
| `permissions` | every permission the manifest asks for is granted. The host test keeps the script's list equal to the manifest's. |
| `platform-signed` | the signature-only permissions are granted |
| `all-files` | the `MANAGE_EXTERNAL_STORAGE` app-op |
| `privapp` | no "not in privapp-permissions allowlist" line for the launcher. With `ro.control_privapp_permissions=enforce` (LineageOS's default), a missing entry stops the boot. |
| `home-role` | HOME resolves to `HomeActivity` |
| `running`, `home-shown` | its process, and `HomeActivity` resumed on the top screen |
| `start` | "Home made in N ms" from the log. A `WARN` over 500 ms. |
| `library` | "library: N systems, M games", and where the games were looked for. A `FAIL` when the read threw. |
| `start-parts` | no `Core.part` failed (a service missing or refused at the start) |
| `storage` | nothing logged about the storage: nearly full (the top screen's notice), the volumes not listed, a preference of the wrong type healed (WARN) |
| `hwd` | subscribed to hypnos-hwd's Thor button (`SKIP` when ThorMenu owns it) |
| `crashes`, `safe-mode` | no `hypnos-crash` report and no FATAL EXCEPTION. When the launcher started in safe mode, it says so and the reports follow (launcher.md, "Fail soft"). |
| `selinux` | the launcher's `avc: denied` lines, as a `WARN` with the lines |
| `bootanimation`, `boot-completed` | `hypnos-bootanimation.zip` is in `/product/media` and has played, and `sys.boot_completed` is 1 |
| `navbar` | `persist.hypnos.navbar` and the `qemu.hw.mainkeys` it sets (`init.hypnos-homeboot.rc`) |
| `firstrun-helper` | `org.hypnos.firstrun` is installed |
| `overlay.*` | the launcher's and home/boot's five overlays are enabled (`cmd overlay list`) |

## Tests

`tools/gaming-lineage/bringup/tests/test-bringup.sh` runs the kit against recorded adb output (`tests/fixtures/<recording>/`, one
file per command, served by `tests/fake-adb`). The `good` recording is a healthy device, where every item passes.
The `bad` recording has each fault the kit knows: the launcher not privileged, a permission absent and one refused,
the all-files app-op ignored, a privapp violation, FallbackHome as HOME, a slow start, the games' read throwing, a
start part failing, hwd not reached, two crashes and safe mode, an SELinux denial, the navigation bar's property
unset, the first run's helper missing, and an overlay disabled or absent. Each fault must come out as its own status, with its evidence in the report. The test also
covers no device, an unknown area, an area run on its own, CRLF line ends, and the scripts parsing and running with
dash. The validator runs it with the other host tests.

A sample report from the `bad` recording starts like this:

```
HypnOS bring-up report
device:      AYN AYN Thor (odin2thor)
HypnOS:      thor oss, LineageOS 24.0-20261209-UNOFFICIAL-odin2thor
type:        userdebug, SELinux Enforcing, kernel 6.1.118-android14-11-hypnos

== top
PASS  top.installed                            /system_ext/priv-app/HypnosLauncher/HypnosLauncher.apk
FAIL  top.privileged                           not privileged (privateFlags: ...): its privileged permissions are never granted
FAIL  top.permissions                          not granted: START_ACTIVITIES_FROM_BACKGROUND MONITOR_INPUT=false
FAIL  top.home-role                            HOME resolves to com.android.settings/.FallbackHome (...)
FAIL  top.safe-mode                            the launcher started in safe mode (two crashes within a minute): the reports follow
...
== 9 passed, 9 failed, 7 warnings, 0 skipped

== evidence: top
--- privapp allowlist violations
W/PackageManager(  987): Privileged permission android.permission.MONITOR_INPUT for package org.hypnos.launcher ... not in privapp-permissions allowlist
--- the crash reports (logcat -s hypnos-crash)
E/hypnos-crash( 2211): CRASH in thread "main" (boot 4, 41230 ms after it)
...
```

## Not checked here

The recordings are written from AOSP's output formats, not captured from a Thor. Nothing has run on a Thor yet. The
first real run should be kept as a third recording (`tests/fixtures/thor-<date>/`, from the same commands), so that a
format that differs on the device shows up in the test.
