#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
VERSION="1.14.9"
URL="https://github.com/SagerNet/sing-box/releases/download/v${VERSION}/sing-box-${VERSION}-android-arm64.tar.gz"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

echo "Downloading sing-box ${VERSION} (android/arm64)..."
curl -fsSL "$URL" -o "$TMP/core.tar.gz"
tar -xzf "$TMP/core.tar.gz" -C "$TMP"
install -m 0755 "$TMP/sing-box-${VERSION}-android-arm64/sing-box" "$ROOT/app/assets/sing-box"
echo "Core placed at app/assets/sing-box"
