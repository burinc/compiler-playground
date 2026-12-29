#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../experiments/blood-jolt"

# The test shards run on x86-64 Ubuntu. Keep their toolchain local to this
# gate. Developers running make bloodlint use the Blood installation on PATH.
if [[ ${GITHUB_ACTIONS:-} == true ]]; then
  version=0.0.26
  sha256=48d8559540831112ae35d5699db990eec5176566eee8e3ac29505fd34e62c1e6
  dir=$(mktemp -d "$RUNNER_TEMP/blood-lint.XXXXXXXX")
  archive="blood-$version-linux-x86_64.tar.gz"
  curl -fsSL --retry 3 -o "$dir/$archive" \
    "https://github.com/anomalyco/blood/releases/download/v$version/$archive"
  echo "$sha256  $dir/$archive" | sha256sum -c -
  tar -xzf "$dir/$archive" -C "$dir"
  rm "$dir/$archive"
  export PATH="$dir:$PATH"
fi

blood --version
blood pkg fetch
blood check --all-errors

# Blood exits successfully on advice. Require zero findings in project sources,
# including tests, without linting the fetched verify package.
blood --frozen --json lint src/ | jq --unbuffered -ser '
  if length != 1 then error("expected one Blood lint report") else .[0] end |
  if .count == 0 and .errors == 0 and .warnings == 0 and .advice == 0 and .findings == []
  then "ok: 0 lint findings"
  else
    (.findings[]? |
      (if .span.file then "\(.span.file):\(.span.line):\(.span.col)" else .def_name end) as $where |
      "\($where): \(.severity) [\(.rule)] \(.message)"),
    ((.message // "Blood lint failed (errors=\(.errors), warnings=\(.warnings), advice=\(.advice))") + "\n" | halt_error(1))
  end'
