# Building the image on a self-hosted runner

The HypnOS image is too big to build on GitHub's free runners: a LineageOS 24.0 tree needs about **300 GB of
disk** and **32 GB of RAM**. Instead, the workflow [`rom-build.yml`](../../.github/workflows/rom-build.yml)
runs [`build-rom.sh`](BUILD.md) on a machine you own or rent, registered with GitHub as a *self-hosted runner*.
You start a build from the Actions tab and download the result from the run.

**Status.** Like the rest of the build, this has not run for real yet. Expect the first run to stop on something
only the real build sees; the run's logs are uploaded when it fails.

## 1. A machine

| | Minimum | Good |
|---|---|---|
| OS | Ubuntu 22.04 or 24.04, x86_64 | Ubuntu 24.04 |
| Disk | 250 GB SSD | 400 GB NVMe (room for ccache) |
| RAM | 16 GB (the script adds 32 GB of swap) | 64 GB |
| CPU | 8 cores | 16-32 cores |

- **A rented cloud VM** works well: any provider's general-purpose or compute-optimised instance with those numbers.
  The first build (sync plus compile) takes a few hours on 16 cores; later builds reuse the tree and take minutes
  to an hour. **Stop the VM between builds** to save money, but keep its disk: the tree and the signing keys live
  there.
- **Your own Linux PC** works the same way.

## 2. Register it

1. In the repository on GitHub: **Settings > Actions > Runners > New self-hosted runner**. Copy the token from the
   `./config.sh` line it shows (it is valid for one hour).
2. On the machine:
   ```
   git clone https://github.com/JorreFog/HypnOS && cd HypnOS
   sudo tools/gaming-lineage/runner/setup-runner.sh --url https://github.com/JorreFog/HypnOS --token <TOKEN>
   ```
   It installs LineageOS's build packages, git-lfs and `repo`, adds swap if RAM is short, creates the user
   `hypnos-builder`, and installs the runner as a service with the label `hypnos-rom`. `--dry-run` shows every
   step first; `--help` lists the options.
3. The runner shows as **Idle** under Settings > Actions > Runners.

## 3. Build

**Actions > Build ROM (self-hosted) > Run workflow**, then choose:

| Input | Meaning |
|---|---|
| edition | `lite` (no Google apps) or `full` (with Google apps) |
| emulators | `core` (RetroArch), `all` or `none` |
| variant | `userdebug` (LineageOS's default) or `user` |
| clean | run every step again (`--force`) instead of resuming |
| release | also make a **draft** GitHub release with the files |

The run's summary page lists the files and their SHA-256 sums. The files are in the run's artifact
`hypnos-thor-<edition>-<run>`, kept 14 days: the signed install zip, `boot.img`, `dtbo.img`, `vbmeta.img`,
`vendor_boot.img`, `recovery.img` and `SHA256SUMS`. Flashing is in [RELEASE.md](RELEASE.md).

If it fails, the artifact `hypnos-thor-logs-<run>` has `build-rom.log`, `out/error.log` and `out/soong.log`. Fix the
cause in this repository and run again: the script resumes where it stopped.

## 4. The signing keys

The first build makes your release keys and backs them up to `/home/hypnos-builder/.hypnos-thor-keys` on the
runner. They never leave the machine through the workflow. **Copy that folder somewhere safe, off the machine.**
Without it, no later build can update a Thor installed from an earlier one without a wipe. If you rebuild the VM,
put the folder back before the next build.

## Safety

A self-hosted runner runs whatever a workflow gives it, so in a public repository:
- `rom-build.yml` starts only by hand (**workflow_dispatch**) and only for the repository owner; it has no push or
  pull-request trigger. `tools/gaming-lineage/tests/test_rom_workflow.py` fails if one is added.
- Don't give any other workflow `runs-on: self-hosted`.
- In **Settings > Actions > General**, set *Fork pull request workflows from outside collaborators* to
  **Require approval for all outside collaborators**.
- The runner's user has no sudo; keep the machine for builds only.
