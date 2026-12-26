#!/usr/bin/env bash
set -euo pipefail

BLOOD="${BLOOD:-/home/postgres/.local/opt/blood-0.0.23/blood}"
if [ ! -x "$BLOOD" ]; then
    BLOOD="$(command -v blood || true)"
    if [ -z "$BLOOD" ] || [ ! -x "$BLOOD" ]; then
        echo "error: blood compiler not found (set BLOOD=/path/to/blood or install blood)" >&2
        exit 1
    fi
fi

if [ -z "${BLOOD_CC:-}" ]; then
    if [ -x /home/postgres/.local/opt/blood-env/clang ]; then
        BLOOD_CC=/home/postgres/.local/opt/blood-env/clang
    elif [ -x /usr/lib/llvm-23/bin/clang ]; then
        BLOOD_CC=/usr/lib/llvm-23/bin/clang
    else
        BLOOD_CC="$(command -v clang || true)"
        if [ -z "$BLOOD_CC" ] || [ ! -x "$BLOOD_CC" ]; then
            echo "error: clang not found (set BLOOD_CC=/path/to/clang or install clang)" >&2
            exit 1
        fi
    fi
fi

export BLOOD_CC
exec "$BLOOD" "$@"
