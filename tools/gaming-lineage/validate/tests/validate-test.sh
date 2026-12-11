#!/usr/bin/env bash
# The validator's own test: runs it over fixtures/bad (a made-up tree in which every file is wrong in one known way)
# and checks that each mistake is reported, then checks that the run fails. Uses the same cache as run.sh; offline
# (run run.sh once first so the cache exists).
#   bash tools/gaming-lineage/validate/tests/validate-test.sh
set -uo pipefail
here=$(cd "$(dirname "$0")" && pwd)
v=$here/..
cache=${GL_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/gaming-lineage-validate}

# options that would validate nothing must stop with status 2, not pass (no cache needed: checked first)
e=$(mktemp -d "${TMPDIR:-/tmp}/gl-selftest-empty.XXXXXX")
for args in "--repo $e/missing" "--repo $e" "--jobs 0" "--jobs x" "--repo" "--bogus" "--only sepolcy" \
            "--skip tests,nmaes" "--only ," "--only bp --skip bp" \
            "--skip names,scripts,xml,bp,mk,props,overlays,aapt2,initrc,sepolicy,tests"; do
    # shellcheck disable=SC2086
    bash "$v/run.sh" --offline --cache "$e/cache" $args > /dev/null 2>&1
    st=$?
    [ $st = 2 ] || { rm -rf "$e"; echo "FAIL run.sh $args exited $st, not 2"; exit 1; }
done
rm -rf "$e"
echo "ok   bad run.sh options stop with status 2"
help=$(bash "$v/run.sh" --help)
for opt in $(grep -oE '^ +--[a-z-]+(\|--[a-z-]+)*\)' "$v/run.sh" | tr -d ' )' | tr '|' ' '); do
    case "$help" in *"$opt"*) ;; *) echo "FAIL run.sh --help does not mention $opt"; exit 1 ;; esac
done
echo "ok   run.sh --help lists every option"

if [ ! -d "$cache/src/system_sepolicy" ] || [ ! -x "$cache/bin/bpcheck" ]; then
    echo "SKIP validator self-test: no validator cache at $cache (run tools/gaming-lineage/validate/run.sh first)"
    exit 0
fi
t=$(mktemp -d "${TMPDIR:-/tmp}/gl-selftest.XXXXXX")
trap 'rm -rf "$t"' EXIT
cp -r "$here/fixtures/bad/." "$t/"
# the forbidden-name fixture is assembled here, so that no file in the repository contains it
printf '# a %s%s %s\n' "Gam" "ma" "OS mention" > "$t/android/etc/names.txt"
echo "fixture" > "$t/android/etc/$(printf '%s%s' "gam" "ma")os-fixture.txt"

out=$t/.out
GL_CACHE=$cache bash "$v/run.sh" --repo "$t" --cache "$cache" --offline --skip tests,aapt2 > "$out" 2>&1
st=$?

pass=0
fail=0
expect() {   # description, fixed string expected in the output
    if grep -qF -- "$2" "$out"; then
        pass=$((pass + 1)); echo "ok   $1"
    else
        fail=$((fail + 1)); echo "FAIL $1 (expected: $2)"
    fi
}
# every check has an error in the tree, so every check must also exit non-zero (one that printed ERROR and
# exited 0 would pass a broken tree)
for c in names scripts xml bp mk props overlays initrc sepolicy; do
    expect "check $c fails"  "FAIL  $c ("
done
expect "Blueprint parse error"        "android/broken/Android.bp:4: Blueprint parser"
expect "unknown module type"          "module type 'cc_bianry' is not registered"
expect "missing source file"          "srcs: does-not-exist.c does not exist"
expect "duplicate module"             "module 'fixture-dup' is also defined"
expect "unresolved own module"        "required: 'hypnos-not-defined-anywhere' looks like ours"
expect "duplicate prop vs LineageOS"  "dalvik.vm.systemuicompilerfilter=everything, but <lineage-24.0>/vendor_lineage/config/common.mk"
expect "our fragments disagree"       "persist.fixture.both"
expect "speed app already listed"     "PRODUCT_DEXPREOPT_SPEED_APPS SystemUI is already listed"
expect "exclusive branches are fine"  "[props]"
expect "unclosed ifeq"                "conditional(s) not closed by endif"
expect "missing inherited makefile"   "gaming/missing.mk: no such file in this repository"
expect "missing PRODUCT_PACKAGES"     "PRODUCT_PACKAGES 'HypnosNotAModule'"
expect "overlay name not upstream"    "bool android/config_fixtureDoesNotExist does not exist"
expect "overlay type mismatch"        "config_dreamsSupported is a <bool> in android but a <integer> here"
expect "unknown init command"         "unknown init command 'chmood'"
expect "unknown service option"       "unknown service option 'usr'"
expect "unknown capability"           "unknown capability SYS_NICER"
expect "XML parse error"              "android/etc/broken.xml: does not parse"
expect "shell parse error"            "android/etc/broken.sh: sh -n"
expect "forbidden name"               "android/etc/names.txt:1: forbidden name"
expect "SELinux neverallow"           "violated by: allow fixture_daemon sysfs_leds:file"
expect "undeclared type in contexts"  "type fixture_no_such_type is not declared"
expect "unlabelled service binary"    "service hypnos-fixture runs /system_ext/bin/hypnos-fixture, which no file_contexts"
expect "forbidden name in a file name" "os-fixture.txt: forbidden name in a file name"
expect "Python syntax error"          "android/etc/broken.py: Python does not compile"
expect "privapp entry without package" "<privapp-permissions> without package="
expect "undeclared default permission" "default permission android.permission.FIXTURE_NOT_DECLARED is not declared"
expect "undefined defaults"           "defaults 'fixture-defaults-nowhere' is not defined"
expect "missing PRODUCT_COPY_FILES src" "PRODUCT_COPY_FILES source vendor/hypnos/android/etc/fixture-nowhere.conf"
expect "bad property name"            "bad property name 'fixture^bad'"
expect "own property without context" "property persist.hypnos.fixture_no_context has no property_contexts entry"
expect "duplicate init service"       "service hypnos-fixture is also defined at android/etc/fixture.rc:5"
expect "relative service binary"      "service fixture-relative: the binary path must be absolute"
expect "unknown group"                "group nosuchgroup: no AID_NOSUCHGROUP"
expect "on without a trigger"         "fixture.rc:18: 'on' without a trigger"
expect "init argument count"          "fixture.rc:19: chmod takes 2-2 arguments, has 1"
expect "init comment ends in \\"       "unknown init command 'chmood2'"
expect "init continuation joins words" "fixture.rc:31: chmod takes 2-2 arguments, has 1"
expect "intent filter, no exported"   "<receiver .Boot> has an intent-filter but no android:exported"
expect "permission declared nowhere"  "uses android.permission.FIXTURE_NOT_DECLARED_ANYWHERE, which neither"
expect "persistent, runtime perm"     "FixtureKeys is persistent and uses android.permission.CAMERA (dangerous)"
expect "receiver without its flag"    "keyapp/src/org/hypnos/fixture/Boot.java:12: registerReceiver without"
expect "key handler path"             "FixtureKeys installs at /system_ext/priv-app/FixtureKeys/FixtureKeys.apk"
expect "key handler class missing"    "key handler class org.hypnos.fixture.NoSuchHandler is not in FixtureKeys"
expect "key handler not kept"         "no -keep for it in FixtureKeys's proguard flags"
expect "key handler arrays pair up"   "config_deviceKeyHandlerLibs has 2 entries but ...Classes 1"
if grep -q "Boot.java:13: registerReceiver" "$out"; then
    fail=$((fail + 1)); echo "FAIL registerReceiver with RECEIVER_NOT_EXPORTED was reported"
else
    pass=$((pass + 1)); echo "ok   registerReceiver with its flag is fine"
fi
expect "Back with no opt-out (API 36)" "FixtureBackApp handles Back (android/app/src/org/fixture/back/Main.java) but its manifest's <application> has no"
expect "receiver without export flag" "android/app/src/org/fixture/back/Main.java:18: registerReceiver without RECEIVER_EXPORTED"
expect "privapp XML on another partition" "FixtureBackApp is on /system_ext but its privapp-permissions-org.fixture.back.xml installs to /product"
expect "a privapp entry for a signature permission" "FixtureBackApp's privapp allowlist names android.permission.MONITOR_INPUT (protectionLevel signature|recents): not a privileged"
expect "a permission capped below the platform" "FixtureBackTwo: uses-permission android.permission.READ_EXTERNAL_STORAGE has maxSdkVersion=32, below the platform's API 37"
expect "an activity's Back left out of the callbacks" "android/app2/src/org/fixture/two/Forgot.java:7: Forgot overrides onBackPressed but registers no OnBackInvokedCallback"
if grep -qE "(Covered|Opted|Key).java:[0-9]+: .*onBackPressed|FixtureBackTwo handles Back" "$out"; then
    fail=$((fail + 1)); echo "FAIL an activity with a callback through its helper, or its own opt-out, was reported"
else
    pass=$((pass + 1)); echo "ok   an activity covered through a helper, or opted out on its own, is not reported"
fi
if grep -qE "Main.java:(17|19|20): registerReceiver" "$out"; then
    fail=$((fail + 1)); echo "FAIL a receiver in a comment, or one with its export flag, was reported"
else
    pass=$((pass + 1)); echo "ok   receivers with an export flag (3 and 5 arguments) and in comments are not reported"
fi
if grep -q "write takes" "$out"; then
    fail=$((fail + 1)); echo "FAIL init's comments and quotes were counted as arguments"
else
    pass=$((pass + 1)); echo "ok   init's comments and quotes are not arguments"
fi
if grep -q "persist.fixture.branch" "$out"; then
    fail=$((fail + 1)); echo "FAIL values in two branches of one ifeq were compared"
else
    pass=$((pass + 1)); echo "ok   values in two branches of one ifeq are not compared"
fi
if [ $st = 0 ]; then
    fail=$((fail + 1)); echo "FAIL run.sh exited 0 on the bad tree"
fi
echo "validator self-test: $pass passed, $fail failed"
[ $fail = 0 ] || { echo "--- validator output:"; cat "$out"; exit 1; }
