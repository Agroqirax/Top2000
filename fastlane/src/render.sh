#!/usr/bin/env bash
# Renders the store graphics in ../metadata/android/en-US/images from the SVGs here.
# Needs rsvg-convert (librsvg) and ImageMagick 7 (magick). Run from anywhere.
set -euo pipefail
src="$(cd "$(dirname "$0")" && pwd)"
images="$src/../metadata/android/en-US/images"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

rsvg-convert "$src/icon.svg" -o "$images/icon.png"
rsvg-convert "$src/tvBanner.svg" -o "$images/tvBanner.png"

# rsvg only loads images next to the SVG, so render the feature graphic in a scratch folder.
cp "$src/featureGraphic.svg" "$tmp/"
cp "$images/phoneScreenshots/1.png" "$tmp/phone-1.png"
cp "$images/phoneScreenshots/2.png" "$tmp/phone-2.png"
rsvg-convert "$tmp/featureGraphic.svg" -o "$tmp/featureGraphic.png"
# No alpha channel: Play rejects feature graphics with one.
magick "$tmp/featureGraphic.png" -background '#B3121A' -alpha remove -alpha off "$images/featureGraphic.png"

for f in "$images"/*.png; do magick "$f" -strip -define png:compression-level=9 "$f"; done
echo "Rendered into $images"
