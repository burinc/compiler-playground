#!/usr/bin/env bash
set -euo pipefail

# Install the pinned Blood toolchain release with SHA-256 verification.
# Usage: ci/install-blood.sh [--no-github-path] [DEST_DIR]

version=0.0.26
write_github_path=true

while [[ $# -gt 0 ]]; do
  case "$1" in
    --no-github-path)
      write_github_path=false
      shift
      ;;
    -*)
      echo "unknown option: $1" >&2
      exit 2
      ;;
    *)
      break
      ;;
  esac
done

case "$(uname -sm)" in
  "Linux x86_64")
    host=linux-x86_64
    sha256=48d8559540831112ae35d5699db990eec5176566eee8e3ac29505fd34e62c1e6
    ;;
  "Linux aarch64")
    host=linux-arm64
    sha256=5dfb7513c951b806aa32caf6c2bfedefd07e509571634624f5f27062ad219870
    ;;
  "Darwin arm64")
    host=macos-arm64
    sha256=d057a989731a975d68da322a5cee546b72dff5a0553ae9a7df0bf3cdbe2bf028
    ;;
  *)
    echo "no pinned Blood $version archive for $(uname -sm)" >&2
    exit 1
    ;;
esac

if [[ $# -gt 0 ]]; then
  dir=$1
elif [[ -n ${RUNNER_TEMP:-} ]]; then
  dir="$RUNNER_TEMP/blood-$version"
else
  dir=$(mktemp -d "${TMPDIR:-/tmp}/blood-$version.XXXXXXXX")
fi

mkdir -p "$dir"
archive="blood-$version-$host.tar.gz"
tmp_archive=$(mktemp "$dir/$archive.XXXXXXXX")
trap 'rm -f "$tmp_archive"' EXIT

curl -fsSL --retry 3 -o "$tmp_archive" \
  "https://github.com/anomalyco/blood/releases/download/v$version/$archive"

if command -v sha256sum >/dev/null 2>&1; then
  echo "$sha256  $tmp_archive" | sha256sum -c -
else
  echo "$sha256  $tmp_archive" | shasum -a 256 -c -
fi

tar -xzf "$tmp_archive" -C "$dir"
rm -f "$tmp_archive"

if [[ ! -x "$dir/blood" || ! -s "$dir/std-store/sysroot.k2" ]]; then
  echo "expected blood and std-store/sysroot.k2 in $dir" >&2
  exit 1
fi

if [[ $write_github_path == true && -n ${GITHUB_PATH:-} ]]; then
  echo "$dir" >> "$GITHUB_PATH"
fi

"$dir/blood" --version
