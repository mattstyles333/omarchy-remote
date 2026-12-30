#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

echo "==> Checking manifest.json"
jq empty manifest.json

echo "==> Checking shell scripts"
bash -n bin/omarchy-remote-setup scripts/check.sh
if command -v shellcheck >/dev/null 2>&1; then
  shellcheck bin/omarchy-remote-setup scripts/check.sh
fi

if [[ -n "${OMARCHY_PATH:-}" ]]; then
  export PATH="${OMARCHY_PATH}/bin:/usr/lib/qt6/bin:${PATH}"
  echo "==> Running omarchy-plugin-validate"
  omarchy-plugin-validate .
  # Quickshell maps qs.* to its config root at runtime. Mirror that for Qt.
  imports=$(mktemp -d)
  trap 'rm -rf "$imports"' EXIT
  cp -R "${OMARCHY_PATH}/shell" "${imports}/qs"
  flags=(-I "${OMARCHY_PATH}/shell" -I "${imports}" --max-warnings 0)
  if [[ ! -d /usr/lib/qt6/qml/Quickshell ]]; then
    flags+=(--import info)
  fi
  echo "==> Running qmllint"
  qmllint "${flags[@]}" ./*.qml pages/*.qml Model.js Qr.js
else
  echo "==> Skipping omarchy-plugin-validate & qmllint (OMARCHY_PATH not set)"
fi

if command -v node >/dev/null 2>&1; then
  echo "==> Verifying Qr.js"
  node -e '
    const fs = require("fs");
    const vm = require("vm");
    const code = fs.readFileSync("Qr.js", "utf8").replace(/^\.pragma\s+library\s*/m, "");
    const ctx = {};
    vm.createContext(ctx);
    vm.runInContext(code, ctx);
    const uri = "omarchy-remote://pair?u=https%3A%2F%2Fabc1234567890def.xyz.opentunnel.xyz&c=0123456789abcdef&n=omarchy-laptop";
    const qr = ctx.encode(uri);
    if (!qr || qr.version < 1 || qr.version > 10) throw new Error("Invalid QR version");
    const expected = qr.version * 4 + 17;
    if (qr.size !== expected || qr.modules.length !== expected) throw new Error("Invalid matrix size");
    // Check 7x7 finder corners
    const isFinderOk = (top, left) => {
      for (let r = 0; r < 7; r++) {
        for (let c = 0; c < 7; c++) {
          const want = r === 0 || r === 6 || c === 0 || c === 6 || (r >= 2 && r <= 4 && c >= 2 && c <= 4);
          if (qr.modules[top + r][left + c] !== want) return false;
        }
      }
      return true;
    };
    if (!isFinderOk(0, 0) || !isFinderOk(0, qr.size - 7) || !isFinderOk(qr.size - 7, 0)) {
      throw new Error("Finder pattern mismatch");
    }
    let dark = 0;
    for (let r = 0; r < qr.size; r++) for (let c = 0; c < qr.size; c++) if (qr.modules[r][c]) dark++;
    if (dark < expected * 4) throw new Error("Too few dark modules: " + dark);
    console.log("  [ok] Qr.js v" + qr.version + " (" + qr.size + "x" + qr.size + ", mask " + qr.mask + ", " + dark + " dark modules)");
  '
fi

if command -v bandage >/dev/null 2>&1; then
  echo "==> Running bandage"
  (cd blood && bandage --fail-on warn .)
else
  echo "==> Skipping bandage (not on PATH)"
fi
