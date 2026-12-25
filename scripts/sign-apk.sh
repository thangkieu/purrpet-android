#!/usr/bin/env bash
# Signs an APK with the release key.
# Usage: sign-apk.sh in.apk out.apk   (reads PURRPET_KEYSTORE_FILE and PURRPET_KEYSTORE_PASSWORD)
set -euo pipefail
apksigner=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
# Purr Pet shares its key with Purr Widgets, where it is named purrlook.
"$apksigner" sign --ks "$PURRPET_KEYSTORE_FILE" --ks-key-alias purrlook --ks-pass env:PURRPET_KEYSTORE_PASSWORD --out "$2" "$1"
