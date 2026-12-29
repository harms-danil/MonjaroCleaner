#!/usr/bin/env bash
# Перерисовать растровую иконку магазина из art/ic_launcher_store.svg
# в app/src/main/res/mipmap-*dpi/ic_launcher.png (нужен Google Chrome).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SVG="$ROOT/art/ic_launcher_store.svg"
CHROME="${CHROME:-/Applications/Google Chrome.app/Contents/MacOS/Google Chrome}"
TMP="$(mktemp -d)"
trap 'rm "$TMP"/*; rmdir "$TMP"' EXIT
cp "$SVG" "$TMP/icon.svg"

for spec in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
  density="${spec%%:*}"
  size="${spec##*:}"
  out="$ROOT/app/src/main/res/mipmap-$density/ic_launcher.png"
  mkdir -p "$(dirname "$out")"
  cat > "$TMP/page.html" <<HTML
<!DOCTYPE html><style>html,body{margin:0;background:transparent;overflow:hidden}img{display:block}</style>
<img src="icon.svg" width="$size" height="$size">
HTML
  "$CHROME" --headless --disable-gpu --hide-scrollbars --force-device-scale-factor=1 \
    --default-background-color=00000000 --window-size="$size,$size" \
    --screenshot="$TMP/$density.png" "file://$TMP/page.html" >/dev/null 2>&1
  cp "$TMP/$density.png" "$out"
  echo "$out ${size}x${size}"
done
