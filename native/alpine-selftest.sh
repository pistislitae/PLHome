#!/usr/bin/env bash
# Checks that Alpine works under the same proot the app ships, without an Android device:
# builds proot (same version, sha256 and patches as build-proot.sh) for this machine, unpacks
# the Alpine minirootfs the app downloads, and runs apk with the app's flags.
#
#   native/alpine-selftest.sh                 # uses ./native/.work/alpine-selftest
#   WORK=/tmp/x native/alpine-selftest.sh
#
# Needs: cc, make, patch, curl, tar, sha256sum, and talloc headers (libtalloc-dev). Build the proot
# on glibc: its source uses struct rlimit64, which musl does not provide.
# It exits non-zero on the first failing check. Android-only behaviour (SELinux, bionic) is not
# covered; that still needs a phone or emulator.
set -uo pipefail

PROOT_VERSION="${PROOT_VERSION:-5.1.107.104}"
PROOT_SHA256="${PROOT_SHA256:-9d9d0901d6838c4f8d09240c69c40417e59c13dd836f77c12cfdb74ab97665dd}"
ALPINE_BRANCH="${ALPINE_BRANCH:-3.25}"
ALPINE_VERSION="${ALPINE_VERSION:-3.25.0}"
# The release an existing install may still have: the test upgrades it to ALPINE_VERSION.
ALPINE_FROM_BRANCH="${ALPINE_FROM_BRANCH:-3.24}"
ALPINE_FROM_VERSION="${ALPINE_FROM_VERSION:-3.24.2}"

here="$(cd "$(dirname "$0")" && pwd)"
work="${WORK:-$here/.work/alpine-selftest}"
log="$work/selftest.log"
mkdir -p "$work"
: > "$log"

say() { printf '%s\n' "$*" | tee -a "$log"; }

for tool in cc make patch curl tar sha256sum; do
  command -v "$tool" > /dev/null || { say "missing tool: $tool"; exit 2; }
done

fail=0
check() { # check <name> <command...>: runs the command, logs its output and the result
  local name=$1; shift
  if "$@" >> "$log" 2>&1; then
    say "PASS $name"
  else
    say "FAIL $name"
    fail=1
  fi
}

# fetch <file> <sha256> <url>...: download (with fallbacks) and verify, like build-proot.sh
fetch() {
  local file=$1 sum=$2; shift 2
  if [[ ! -f "$file" ]] || ! echo "$sum  $file" | sha256sum -c --quiet 2>/dev/null; then
    for url in "$@"; do curl -fsSL --retry 2 --max-time 180 -o "$file" "$url" && break; done
  fi
  echo "$sum  $file" | sha256sum -c --quiet
}

cd "$work"
say "== proot $PROOT_VERSION"
fetch "proot-$PROOT_VERSION.tar.gz" "$PROOT_SHA256" \
  "https://github.com/termux/proot/archive/v$PROOT_VERSION.tar.gz" || { say "FAIL proot source checksum"; exit 1; }
[[ -d "proot-$PROOT_VERSION" ]] || tar -xzf "proot-$PROOT_VERSION.tar.gz"

rm -rf proot-build && cp -r "proot-$PROOT_VERSION" proot-build
(
  cd proot-build/src
  # Newer compilers reject implicit declarations; build-proot.sh applies the same fix.
  [[ -f extension/ashmem_memfd/ashmem_memfd.c ]] && sed -i '1i #include <string.h>' extension/ashmem_memfd/ashmem_memfd.c
  for p in "$here"/patches/proot-*.patch; do patch -s -p1 -d .. < "$p" || exit 1; done
  export PROOT_UNBUNDLE_LOADER=/nonexistent
  export CPPFLAGS="${CPPFLAGS:-} -DARG_MAX=131072 -DVERSION=\\\"$PROOT_VERSION\\\""
  # The 32-bit loader (for 32-bit guests) needs gcc multilib, which arm64 hosts lack. This test
  # runs a 64-bit Alpine, so the 64-bit loader is the one that matters.
  make -j"$(nproc)" HAS_LOADER_32BIT= proot
) >> "$log" 2>&1
if [[ -x proot-build/src/proot && -x proot-build/src/loader/loader ]]; then
  say "PASS build proot"
else
  say "FAIL build proot"; exit 1
fi
proot="$work/proot-build/src/proot"
loader="$work/proot-build/src/loader/loader"

# minirootfs <branch> <version> <dir>: download the Alpine minirootfs the app uses, check it against
# Alpine's .sha256, and unpack it into <dir>.
minirootfs() {
  local branch=$1 version=$2 dir=$3 arch base name want
  arch="$(uname -m)"
  base="https://dl-cdn.alpinelinux.org/alpine/v$branch/releases/$arch"
  name="alpine-minirootfs-$version-$arch.tar.gz"
  curl -fsSL -o "$name.sha256" "$base/$name.sha256" || { say "FAIL minirootfs checksum download ($version)"; return 1; }
  want="$(cut -d' ' -f1 "$name.sha256")"
  if [[ ! -f "$name" ]] || [[ "$(sha256sum "$name" | cut -d' ' -f1)" != "$want" ]]; then
    curl -fsSL --retry 2 -o "$name" "$base/$name" || { say "FAIL minirootfs download ($version)"; return 1; }
  fi
  [[ "$(sha256sum "$name" | cut -d' ' -f1)" == "$want" ]] || { say "FAIL minirootfs checksum ($version)"; return 1; }
  say "PASS minirootfs checksum $version ($arch)"
  rm -rf "$dir" && mkdir "$dir"
  tar -xzf "$name" -C "$dir" --numeric-owner --no-same-owner || { say "FAIL unpack minirootfs $version"; return 1; }
  cp /etc/resolv.conf "$dir/etc/resolv.conf" 2>/dev/null || true
}

# rewrite_repos <file> <from-branch> <to-branch>: the same change AlpineReleaseCore.repositoriesFor
# makes: release lines move to the new branch, comment lines stay as they are.
rewrite_repos() {
  local from=${2//./\\.}
  sed -i -e "/^[[:space:]]*#/!s#/v${from}/#/v$3/#" "$1"
}

# guest runs a shell command the way Alpine.command() does: same proot flags, clean environment.
say "== Alpine $ALPINE_VERSION (new installs)"
minirootfs "$ALPINE_BRANCH" "$ALPINE_VERSION" "$work/rootfs" || exit 1

guest_in() {
  local root=$1; shift
  PROOT_LOADER="$loader" PROOT_TMP_DIR="$work/ptmp" \
    "$proot" -0 --link2symlink --kill-on-exit -r "$root" -w /root \
    -b /dev -b /proc -b /sys \
    /usr/bin/env -i HOME=/root USER=root LANG=C.UTF-8 TERM=xterm-256color TMPDIR=/tmp \
    PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
    /bin/sh -c "$1"
}
guest() { guest_in "$work/rootfs" "$1"; }
mkdir -p "$work/ptmp"

say "== guest"
check "alpine release is $ALPINE_VERSION" guest "grep -qx '$ALPINE_VERSION' /etc/alpine-release"
check "apk update" guest "apk update"
check "apk add git python3" guest "apk add --no-cache git python3"
check "git and python3 run" guest "git --version && python3 -c 'print(42)'"

# The pattern apk uses to write its database: O_TMPFILE, then linkat(/proc/self/fd/N).
cat > "$work/rootfs/root/linkat-test.py" <<'PY'
import os, sys
d = sys.argv[1]
fd = os.open(d, os.O_TMPFILE | os.O_WRONLY, 0o644)
os.write(fd, b"hello")
target = os.path.join(d, "linked-file")
os.link(f"/proc/self/fd/{fd}", target, follow_symlinks=True)
assert open(target, "rb").read() == b"hello"
os.unlink(target)
PY
check "O_TMPFILE + linkat(/proc/self/fd) in /root" guest "python3 /root/linkat-test.py /root"
check "O_TMPFILE + linkat(/proc/self/fd) in /var/cache" guest "python3 /root/linkat-test.py /var/cache"
check "apk info" guest "apk info -e git python3"

say "== upgrade $ALPINE_FROM_VERSION -> $ALPINE_VERSION (an existing install)"
if minirootfs "$ALPINE_FROM_BRANCH" "$ALPINE_FROM_VERSION" "$work/rootfs-old"; then
  old="$work/rootfs-old"
  check "starts at $ALPINE_FROM_VERSION" guest_in "$old" "grep -qx '$ALPINE_FROM_VERSION' /etc/alpine-release"
  rewrite_repos "$old/etc/apk/repositories" "$ALPINE_FROM_BRANCH" "$ALPINE_BRANCH"
  check "repositories name v$ALPINE_BRANCH" grep -q "/v$ALPINE_BRANCH/" "$old/etc/apk/repositories"
  check "apk update on the new index" guest_in "$old" "apk update"
  check "apk upgrade --available" guest_in "$old" "apk upgrade --available"
  check "release is $ALPINE_VERSION after the upgrade" guest_in "$old" "grep -qx '$ALPINE_VERSION' /etc/alpine-release"
  check "packages install after the upgrade" guest_in "$old" "apk add --no-cache git python3 && python3 -c 'print(42)'"
else
  say "FAIL upgrade test: could not fetch $ALPINE_FROM_VERSION"
  fail=1
fi

if (( fail )); then
  say "RESULT FAIL (log: $log)"
  exit 1
fi
say "RESULT PASS (log: $log)"
