#!/bin/sh
set -eu

apk=$1
base_name=$(sed -n 's/^def baseVersionName = "\([^"]*\)"$/\1/p' gradle/hail-versioning.gradle)
base_code=$(sed -n 's/^def baseVersionCode = \([0-9]*\)$/\1/p' gradle/hail-versioning.gradle)
[ -n "$base_name" ] && [ -n "$base_code" ] || { echo "ERROR: Missing base version" >&2; exit 1; }

case "${CI_PIPELINE_IID:-}" in
    ''|0*|*[!0-9]*) echo "ERROR: Invalid CI_PIPELINE_IID" >&2; exit 1 ;;
esac
case "${CI_COMMIT_SHA:-}" in
    *[!0-9a-f]*|'') echo "ERROR: Invalid CI_COMMIT_SHA" >&2; exit 1 ;;
esac
[ "${#CI_COMMIT_SHA}" -eq 40 ] || { echo "ERROR: Invalid CI_COMMIT_SHA length" >&2; exit 1; }
short_sha=$(printf '%s' "$CI_COMMIT_SHA" | cut -c1-8)
if [ "${CI_COMMIT_SHORT_SHA+x}" = x ] && [ "$CI_COMMIT_SHORT_SHA" != "$short_sha" ]; then
    echo "ERROR: CI_COMMIT_SHORT_SHA does not match CI_COMMIT_SHA" >&2
    exit 1
fi
# Bound the input before shell arithmetic to avoid overflow.
[ "${#CI_PIPELINE_IID}" -le 10 ] && [ "$CI_PIPELINE_IID" -le $((2100000000 - base_code)) ] || {
    echo "ERROR: CI_PIPELINE_IID exceeds the Android versionCode limit" >&2
    exit 1
}
expected_name="${base_name}-p${CI_PIPELINE_IID}+${short_sha}"
expected_code=$((base_code + CI_PIPELINE_IID))
aapt="${ANDROID_HOME}/build-tools/34.0.0/aapt"
[ -x "$aapt" ] || { echo "ERROR: aapt missing" >&2; exit 1; }
if ! xmltree=$("$aapt" dump xmltree "$apk" AndroidManifest.xml); then
    echo "ERROR: Could not read APK manifest" >&2
    exit 1
fi
if ! manifest=$(printf '%s\n' "$xmltree" | awk '
    /^[[:space:]]*E: manifest([[:space:]]|$)/ { found = 1; next }
    found && /^[[:space:]]*E: / { exit }
    found { print }
    END { if (!found) exit 1 }
'); then
    echo "ERROR: Manifest element missing from APK" >&2
    exit 1
fi
actual_package=$(printf '%s\n' "$manifest" | sed -n 's/^[[:space:]]*A: package="\([^"]*\)".*$/\1/p')
actual_name=$(printf '%s\n' "$manifest" | sed -n 's/^[[:space:]]*A: android:versionName(0x0101021c)="\([^"]*\)".*$/\1/p')
actual_code_hex=$(printf '%s\n' "$manifest" | sed -n 's/^[[:space:]]*A: android:versionCode(0x0101021b)=(type 0x10)\(0x[0-9a-fA-F]*\).*$/\1/p')
case "$actual_code_hex" in
    0x*) actual_code_digits=${actual_code_hex#0x} ;;
    *) actual_code_digits= ;;
esac
case "$actual_code_digits" in
    ''|*[!0-9a-fA-F]*) echo "ERROR: Invalid APK versionCode: $actual_code_hex" >&2; exit 1 ;;
esac
[ "${#actual_code_digits}" -le 8 ] || { echo "ERROR: APK versionCode is too large" >&2; exit 1; }
actual_code=$((actual_code_hex))
[ "$actual_package" = "com.weartak.plugin.hail" ] &&
    [ "$actual_code" = "$expected_code" ] && [ "$actual_name" = "$expected_name" ] || {
    echo "ERROR: APK package or version does not match expected CI identity" >&2
    printf '%s\n' "$manifest" >&2
    exit 1
}
echo "Verified APK manifest: $actual_package $actual_name ($actual_code)"
