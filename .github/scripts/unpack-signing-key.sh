#!/usr/bin/env bash
# Turns the GYEOL_KEY secret ("password:base64 of the key file") into what the build reads.
set -euo pipefail

if [ -z "${SIGNING_KEY:-}" ]; then
  echo "No signing key, so the APK gets a debug signature."
  exit 0
fi

# Says what is wrong without showing any of the value.
if [ "${#SIGNING_KEY}" -lt 1000 ] || ! [[ "$SIGNING_KEY" =~ ^[A-Za-z0-9]+:[A-Za-z0-9+/]+=*$ ]]; then
  echo "::error::GYEOL_KEY does not look like what tools/make-signing-key.cmd copies. Paste it again."
  exit 1
fi

password="${SIGNING_KEY%%:*}"
echo "::add-mask::$password"
key_file="$RUNNER_TEMP/gyeol-release.p12"
printf '%s' "${SIGNING_KEY#*:}" | base64 --decode > "$key_file"
{
  echo "GYEOL_KEYSTORE_FILE=$key_file"
  echo "GYEOL_KEYSTORE_PASSWORD=$password"
} >> "$GITHUB_ENV"
