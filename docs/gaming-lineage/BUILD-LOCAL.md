# Building HypnOS on your own Linux PC, with a Claude Code agent

This page takes you from a Linux PC to a flashable HypnOS for the AYN Thor. Claude Code runs on the PC and does
the work: it checks the machine, runs the build script, reads the logs when something stops, fixes the cause in
this repository, and reports back. You stay in charge of three things: installing packages with `sudo`, your
signing keys, and flashing the Thor.

It is written for a PC with **32 GB of RAM and about 300 GB free**. That is enough with the two options this page
uses: `--shallow` and a small `--ccache`. The full manual procedure is in [BUILD.md](BUILD.md), and flashing is in
[RELEASE.md](RELEASE.md).

**Status.** Nothing has been built on real hardware yet. Expect the first build to stop at least once on something
that only the real Android build can see. That is what the agent is for: it fixes the cause and runs the build again.

## What you need

| | |
|---|---|
| OS | 64-bit Ubuntu 24.04 or 22.04 LTS (other distributions work if they have the same packages; Ubuntu is what LineageOS documents) |
| CPU | x86_64, 8 or more cores. Fewer cores just takes longer. |
| RAM | 32 GB, plus 16 GB of swap (step 2) |
| Disk | about 300 GB free on an SSD, on one file system: the tree (~220 GB with `--shallow`), the cache (15 GB), the result (~3 GB) |
| Network | a fast, steady connection; the first download is about 60-80 GB |
| Time | the first download takes 1-3 hours; the first build takes 2-5 hours on 8-16 cores. Rebuilds are much faster. |
| Claude Code | a Claude account with Claude Code access (step 3) |

## 1. Packages

```
sudo apt update
sudo apt install bc bison build-essential ccache curl flex g++-multilib gcc-multilib git git-lfs gnupg gperf \
    imagemagick lib32readline-dev lib32z1-dev libelf-dev lz4 libsdl1.2-dev libssl-dev libxml2 libxml2-utils lzop \
    pngcrush rsync schedtool squashfs-tools xsltproc zip zlib1g-dev python3 python-is-python3 openssl unzip \
    adb fastboot
git lfs install

mkdir -p ~/bin
curl -o ~/bin/repo https://storage.googleapis.com/git-repo-downloads/repo && chmod a+x ~/bin/repo
grep -q 'HOME/bin' ~/.profile || echo 'export PATH="$HOME/bin:$PATH"' >> ~/.profile
export PATH="$HOME/bin:$PATH"

git config --global user.name "Your Name"     # repo needs these, even though nothing is pushed
git config --global user.email "you@example.com"
```

`adb` and `fastboot` from Ubuntu can be old. If flashing complains later, use Google's current platform-tools
instead (35 or newer).

## 2. Swap

The build can briefly need more than 32 GB. 16 GB of swap stops it from being killed:

```
swapon --show                       # already 16 GB or more? skip the rest
sudo fallocate -l 16G /swapfile-hypnos
sudo chmod 600 /swapfile-hypnos
sudo mkswap /swapfile-hypnos
sudo swapon /swapfile-hypnos
echo '/swapfile-hypnos none swap sw 0 0' | sudo tee -a /etc/fstab
```

Put the swap file on a different disk from the build if you can: it uses 16 GB of the 300.

## 3. Claude Code

```
curl -fsSL https://claude.ai/install.sh | bash     # or: npm install -g @anthropic-ai/claude-code
claude --version
```

Run `claude` once and sign in. See Anthropic's Claude Code documentation if the installer has changed.

## 4. This repository

```
mkdir -p ~/src && cd ~/src
git clone https://github.com/JorreFog/HypnOS.git
cd HypnOS
git checkout claude/keen-tesla-06awx9    # until pull request #1 is merged; after that, stay on main
```

The build tree goes **outside** this checkout, in `~/android/hypnos-thor`. The build script links this checkout
into the tree, so a fix made here is used by the next build.

## 5. Start the agent

From `~/src/HypnOS`, run `claude` and paste this prompt:

> Build HypnOS (a gaming LineageOS for the AYN Thor) on this PC from this checkout, and stay with it until there is
> a flashable result or a problem only I can fix.
>
> 1. Read `docs/gaming-lineage/BUILD-LOCAL.md` and `docs/gaming-lineage/BUILD.md`, then
>    `tools/gaming-lineage/build-rom.sh --help`.
> 2. Check the machine: `nproc`, `free -g`, `swapon --show`, `df -h ~`. Check that every tool in BUILD-LOCAL.md
>    step 1 is installed. If a package is missing, give me the exact `sudo apt install` line and wait. Never run
>    sudo yourself.
> 3. Run a dry run and read all of it before running anything:
>    `tools/gaming-lineage/build-rom.sh --dry-run --shallow --ccache 15 --dir ~/android/hypnos-thor --dist ~/hypnos-dist --keys ~/.hypnos-thor-keys`
> 4. Run the same command without `--dry-run`. Run it in the background, with output written to
>    `~/hypnos-build.log`. The download and the build take hours: check the log every few minutes, and tell me
>    which step it is on.
> 5. If it stops, find the root cause in the log (`out/error.log` and the tail of the build log), fix it in this
>    repository (never only in the LineageOS tree), run that area's host tests (BUILD.md lists them), commit the fix
>    on a new local branch, and run the script again. It resumes where it stopped. Don't delete the tree to "start
>    clean" unless I agree, and never use `--force` on the sync. If the same step fails three times, stop and
>    explain.
> 6. Never print, copy, commit or upload anything from `~/.hypnos-thor-keys` or `vendor/lineage-priv/keys`.
>    Remind me to back that folder up once it exists. Don't push anything to GitHub; I'll decide later.
> 7. When it finishes, list the files in `~/hypnos-dist`, check them against `SHA256SUMS`, and show me the flashing
>    steps the script printed. Don't flash anything.
> 8. At the end, give me a short report: how long each step took, the peak disk use, every fix you committed (with
>    the commit IDs), and anything that only the real device can confirm.

Claude Code asks before running commands. You can approve each one, or allow `build-rom.sh` for the session. Leave
the agent and the terminal open while it works. If you close it, start `claude` again in the same folder and
ask it to check `~/hypnos-build.log` and resume. The script picks up where it stopped.

## 6. Your signing keys

The first build makes your release keys and backs them up to `~/.hypnos-thor-keys`. **Copy that folder somewhere
safe and private** (an encrypted USB stick, a password manager), and never into the repository or a public place.
Every later HypnOS update for your Thor must be signed with the same keys. Without them, the next update needs a
full wipe.

## 7. Flashing

Follow [RELEASE.md, Flashing](RELEASE.md#3-flashing-first-install) with the files in `~/hypnos-dist/<build>/`. The
first install unlocks the bootloader, which **erases the Thor**. Back up saves and screenshots first, and keep
AYN's stock image or your own dump ready ([RELEASE.md, section 5](RELEASE.md#5-going-back-to-ayns-stock-android-13)).

After the first boot, run the bring-up kit ([bringup.md](bringup.md)) and send its report back to Claude Code. It
turns what the device reports into fixes.

## Disk, if it gets tight

- `--shallow` is chosen when the tree is first set up. To change it later, the tree has to be synced again.
- `--ccache 0` turns the cache off and saves 15 GB, but rebuilds become slower.
- `--emulators none` leaves the emulator APKs out of the image. They can be installed later.
- `--edition full` (Google Play) adds the gapps project, about 5 GB more.
- After a good build, `m installclean` in the tree, run after `source build/envsetup.sh && breakfast hypnos_thor`,
  frees the built images but keeps what makes the next build fast.
