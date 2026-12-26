#!/usr/bin/env bash
set -euo pipefail

BLOOD="${BLOOD:-/home/postgres/.local/opt/blood-0.0.23/blood}"
if [ ! -x "$BLOOD" ]; then
    BLOOD="$(command -v blood)"
fi

if [ -z "${BLOOD_CC:-}" ]; then
    if [ -x /home/postgres/.local/opt/blood-env/clang ]; then
        BLOOD_CC=/home/postgres/.local/opt/blood-env/clang
    elif [ -x /usr/lib/llvm-23/bin/clang ]; then
        BLOOD_CC=/usr/lib/llvm-23/bin/clang
    else
        BLOOD_CC="$(command -v clang)"
    fi
fi

export BLOOD_CC
exec "$BLOOD" "$@"
