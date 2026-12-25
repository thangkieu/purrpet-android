#!/usr/bin/env bash
# Checks that an APK is signed with the release key, so phones that have the app accept it as an update.
# Usage: check-signer.sh app.apk   (reads SIGNER_SHA256)
set -euo pipefail
apksigner=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
signer=$("$apksigner" verify --print-certs "$1" | sed -n 's/^.*Signer.*certificate SHA-256 digest: //p' | sort -u)
echo "$1 is signed by $signer"
if [ "$signer" != "$SIGNER_SHA256" ]; then
  echo "This is not the pinned release key ($SIGNER_SHA256)"
  exit 1
fi
