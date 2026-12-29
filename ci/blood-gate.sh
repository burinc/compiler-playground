#!/bin/sh
# Run on a quiet Blood host outside shared CI runners.
# Arguments go to the same entry point used locally. No PR or release tokens.
set -eu
cd "$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
bb benchmarks/blood-gate/test.bb || exit 2
if [ "$#" -eq 0 ]; then set -- quick; fi
exec bb benchmarks/blood-gate.bb "$@"
