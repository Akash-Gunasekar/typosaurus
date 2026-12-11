#!/usr/bin/env bash
# Downloads the built-in speech engine for the Windows installer into desktop/resources/windows/whisper:
# whisper.cpp's server (CPU build, MIT licence) and the Whisper "base" model (MIT licence), each checked against a
# pinned SHA-256. Run from the repository root (Git Bash on Windows works). Used by .github/workflows/desktop-windows.yml.
set -euo pipefail

WHISPER_CPP_RELEASE="b5907"
ZIP_SHA256="ecca07b277d943e9b9f4712856a144b857271a6b333104e511e1988e80db582b"
MODEL="ggml-base.bin"
MODEL_SHA256="60ed5bc3dd14eea856493d334349b405782ddcaf0028d4b5df4088345fba2efe"

DEST="desktop/resources/windows/whisper"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
mkdir -p "$DEST"

check() { # file expected-sha256
  local got; got="$(sha256sum "$1" | cut -d' ' -f1)"
  if [ "$got" != "$2" ]; then echo "Checksum mismatch for $1: got $got, expected $2" >&2; exit 1; fi
}

curl -fsSL -o "$TMP/whisper.zip" "https://github.com/ggml-org/whisper.cpp/releases/download/$WHISPER_CPP_RELEASE/whisper-bin-x64.zip"
check "$TMP/whisper.zip" "$ZIP_SHA256"
# Extract with whatever this machine has: GitHub's Windows images stopped shipping unzip in December 2026, and on
# Windows "python3" may only be the Microsoft Store placeholder, so PowerShell comes before Python.
if command -v unzip > /dev/null; then
  unzip -q "$TMP/whisper.zip" -d "$TMP/unzipped"
elif command -v powershell > /dev/null; then
  powershell -NoProfile -Command "Expand-Archive -LiteralPath '$(cygpath -w "$TMP/whisper.zip")' -DestinationPath '$(cygpath -w "$TMP/unzipped")'"
else
  python3 -m zipfile -e "$TMP/whisper.zip" "$TMP/unzipped"
fi
# Only what whisper-server needs: the server, whisper.dll and the ggml CPU back ends (one is picked at run time).
cp "$TMP/unzipped/Release/whisper-server.exe" "$TMP/unzipped/Release/whisper.dll" "$TMP"/unzipped/Release/ggml*.dll "$DEST/"
curl -fsSL -o "$DEST/LICENSE-whisper.cpp.txt" "https://raw.githubusercontent.com/ggml-org/whisper.cpp/$WHISPER_CPP_RELEASE/LICENSE"

if [ ! -f "$DEST/$MODEL" ] || [ "$(sha256sum "$DEST/$MODEL" | cut -d' ' -f1)" != "$MODEL_SHA256" ]; then
  curl -fsSL -o "$DEST/$MODEL" "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$MODEL"
fi
check "$DEST/$MODEL" "$MODEL_SHA256"

echo "Speech engine ready in $DEST:"
ls -la "$DEST"
