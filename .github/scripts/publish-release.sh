#!/usr/bin/env bash
# Publishes the given APK as a GitHub release, unless its version is already out.
set -euo pipefail

apk="$1"
tools="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)"
version="$("$tools/aapt2" dump badging "$apk" | sed -n "s/^package:.* versionName='\([^']*\)'.*/\1/p")"
tag="v$version"

if gh release view "$tag" > /dev/null 2>&1; then
  echo "$tag is already out."
  exit 0
fi

# An APK with a debug signature could never be updated by a later release.
"$tools/apksigner" verify --print-certs "$apk" | grep "CN=Gyeol"

notes=(--generate-notes)
if [ -f "release-notes/$version.md" ]; then notes=(--notes-file "release-notes/$version.md"); fi

mv "$apk" "Gyeol-$version.apk"
gh release create "$tag" "Gyeol-$version.apk" \
  --target "$GITHUB_SHA" \
  --title "Gyeol $version" \
  "${notes[@]}" \
  --prerelease
