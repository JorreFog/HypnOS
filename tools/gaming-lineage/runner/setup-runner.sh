#!/usr/bin/env bash
# setup-runner.sh: turns a fresh Ubuntu 22.04/24.04 x86_64 machine (a rented cloud VM or a PC) into the self-hosted
# GitHub Actions runner that builds the HypnOS image (.github/workflows/rom-build.yml, docs/gaming-lineage/RUNNER.md).
#
#   sudo tools/gaming-lineage/runner/setup-runner.sh --url https://github.com/OWNER/REPO --token TOKEN [options]
#
# TOKEN is the one-time registration token from the repository's Settings > Actions > Runners > New self-hosted
# runner (it expires after an hour; it is not a personal access token and is not stored).
#
# What it does, each step skipped when already done:
#   1. checks the machine: x86_64 Linux, disk and RAM (warns under 300 GB / 32 GB, stops under 200 GB / 16 GB)
#   2. installs LineageOS's build packages, git-lfs and repo
#   3. adds swap when RAM is under 32 GB and there is little swap
#   4. makes the user the runner works as (default: hypnos-builder), with ccache at 50 GB
#   5. downloads the Actions runner, registers it with the labels self-hosted, linux, x64, hypnos-rom, and installs
#      it as a service that starts at boot
# Options:
#   --user NAME        the runner's user (default hypnos-builder)
#   --name NAME        the runner's name on GitHub (default: hypnos-rom-<hostname>)
#   --runner-version V the Actions runner release (default: the latest, asked of GitHub)
#   --no-swap          don't add swap
#   --dry-run          print what would be done, change nothing
set -euo pipefail

URL= TOKEN= RUSER=hypnos-builder NAME= RVERSION= SWAP=1 DRY=0
usage() { sed -n '2,24p' "$0" | sed 's/^# \{0,1\}//'; }
while [ $# -gt 0 ]; do
    case "$1" in
        --url) URL=${2:?}; shift 2 ;;
        --token) TOKEN=${2:?}; shift 2 ;;
        --user) RUSER=${2:?}; shift 2 ;;
        --name) NAME=${2:?}; shift 2 ;;
        --runner-version) RVERSION=${2:?}; shift 2 ;;
        --no-swap) SWAP=0; shift ;;
        --dry-run) DRY=1; shift ;;
        -h|--help) usage; exit 0 ;;
        *) echo "unknown option: $1" >&2; usage >&2; exit 2 ;;
    esac
done
[ -n "$URL" ] || { echo "--url is required (https://github.com/OWNER/REPO)" >&2; exit 2; }
case "$URL" in https://github.com/*/*) ;; *) echo "--url must be https://github.com/OWNER/REPO" >&2; exit 2 ;; esac
[ -n "$TOKEN" ] || [ "$DRY" = 1 ] || { echo "--token is required (Settings > Actions > Runners > New self-hosted runner)" >&2; exit 2; }
case "$RUSER" in *[!a-z0-9_-]*|'') echo "--user: lower-case letters, digits, - and _ only" >&2; exit 2 ;; esac
NAME=${NAME:-hypnos-rom-$(hostname -s)}

say() { printf '== %s\n' "$*"; }
run() { if [ "$DRY" = 1 ]; then printf '   would run: %s\n' "$*"; else "$@"; fi; }

# ---- 1. the machine
say "machine"
[ "$(uname -m)" = x86_64 ] || { echo "x86_64 Linux only (LineageOS's build tools are x86_64)" >&2; exit 1; }
[ "$DRY" = 1 ] || [ "$(id -u)" = 0 ] || { echo "run it with sudo" >&2; exit 1; }
# the tree goes in the runner user's home, under /home
disk_gb=$(df -Pk /home 2>/dev/null | awk 'NR==2 {print int($4/1048576)}')
mem_gb=$(awk '/MemTotal/ {print int($2/1048576 + 0.5)}' /proc/meminfo)
echo "   free disk: ${disk_gb} GB, RAM: ${mem_gb} GB, CPUs: $(nproc)"
[ "$disk_gb" -ge 200 ] || { echo "under 200 GB free: a LineageOS tree and one build need about 300 GB" >&2; [ "$DRY" = 1 ] || exit 1; }
[ "$disk_gb" -ge 300 ] || echo "   warning: under 300 GB free; a build without ccache may just fit"
[ "$mem_gb" -ge 15 ] || { echo "under 16 GB of RAM: Soong runs out of memory" >&2; [ "$DRY" = 1 ] || exit 1; }

# ---- 2. packages (LineageOS's build guide; liblz4-tool is gone from 24.04, lz4 replaces it)
say "packages"
pkgs="bc bison build-essential ccache curl flex g++-multilib gcc-multilib git git-lfs gnupg gperf imagemagick
lib32readline-dev lib32z1-dev libelf-dev lz4 libsdl1.2-dev libssl-dev libxml2 libxml2-utils lzop pngcrush rsync
schedtool squashfs-tools xsltproc zip unzip zlib1g-dev python3 python-is-python3 python3-pip openssl jq"
run apt-get update -q
# shellcheck disable=SC2086
run env DEBIAN_FRONTEND=noninteractive apt-get install -y -q $pkgs
if [ "$DRY" = 1 ] || ! command -v repo >/dev/null 2>&1; then
    run curl -fsSL -o /usr/local/bin/repo https://storage.googleapis.com/git-repo-downloads/repo
    run chmod 0755 /usr/local/bin/repo
fi

# ---- 3. swap
if [ "$SWAP" = 1 ] && [ "$mem_gb" -lt 32 ]; then
    swap_gb=$(awk '/SwapTotal/ {print int($2/1048576)}' /proc/meminfo)
    if [ "$swap_gb" -lt 16 ] && [ ! -e /swapfile-hypnos ]; then
        say "swap: 32 GB at /swapfile-hypnos (RAM is ${mem_gb} GB)"
        run fallocate -l 32G /swapfile-hypnos
        run chmod 600 /swapfile-hypnos
        run mkswap /swapfile-hypnos
        run swapon /swapfile-hypnos
        if [ "$DRY" = 1 ] || ! grep -q swapfile-hypnos /etc/fstab; then
            run sh -c 'echo "/swapfile-hypnos none swap sw 0 0" >> /etc/fstab'
        fi
    fi
fi

# ---- 4. the runner's user
say "user $RUSER"
if ! id "$RUSER" >/dev/null 2>&1; then
    run useradd --create-home --shell /bin/bash "$RUSER"
fi
uhome=$(getent passwd "$RUSER" | cut -d: -f6 || true)
uhome=${uhome:-/home/$RUSER}
run sudo -u "$RUSER" git config --global user.name "HypnOS builder"
run sudo -u "$RUSER" git config --global user.email "builder@localhost"
run sudo -u "$RUSER" git config --global color.ui false
run sudo -u "$RUSER" git lfs install
run sudo -u "$RUSER" ccache -M 50G
run sudo -u "$RUSER" mkdir -p "$uhome/android/hypnos-thor" "$uhome/hypnos-dist"

# ---- 5. the Actions runner
say "actions runner $NAME"
rdir="$uhome/actions-runner"
if [ -f "$rdir/.runner" ]; then
    echo "   already registered ($rdir/.runner); to register again: cd $rdir && sudo ./svc.sh uninstall && sudo -u $RUSER ./config.sh remove"
else
    if [ -z "$RVERSION" ]; then
        if [ "$DRY" = 1 ]; then RVERSION=LATEST
        else RVERSION=$(curl -fsSL https://api.github.com/repos/actions/runner/releases/latest | jq -r .tag_name | sed 's/^v//')
        fi
    fi
    tarball="actions-runner-linux-x64-${RVERSION}.tar.gz"
    run sudo -u "$RUSER" mkdir -p "$rdir"
    run sudo -u "$RUSER" curl -fsSL -o "$rdir/$tarball" \
        "https://github.com/actions/runner/releases/download/v${RVERSION}/${tarball}"
    run sudo -u "$RUSER" tar -xzf "$rdir/$tarball" -C "$rdir"
    run "$rdir/bin/installdependencies.sh"
    # the token goes to config.sh only (a one-hour registration token; not written anywhere by this script)
    if [ "$DRY" = 1 ]; then
        echo "   would run: ./config.sh --unattended --url $URL --token *** --name $NAME --labels hypnos-rom --work _work --replace"
    else
        (cd "$rdir" && sudo -u "$RUSER" ./config.sh --unattended --url "$URL" --token "$TOKEN" \
            --name "$NAME" --labels hypnos-rom --work _work --replace)
    fi
    run sh -c "cd '$rdir' && ./svc.sh install '$RUSER' && ./svc.sh start"
fi

say "done"
cat <<EOF
The runner "$NAME" should now show as Idle under Settings > Actions > Runners.
Start a build: Actions > "Build ROM (self-hosted)" > Run workflow.
The tree:       $uhome/android/hypnos-thor  (kept between builds)
The keys:       $uhome/.hypnos-thor-keys    (made by the first build: BACK THEM UP, off this machine)
The results:    $uhome/hypnos-dist/run-N    (and the run's artifact on GitHub)
EOF
