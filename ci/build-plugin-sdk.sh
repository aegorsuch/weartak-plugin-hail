#!/bin/sh
set -eu
set +x

SDK_REPOSITORY="https://git.tak.gov/weartak-plugins/weartak-plugin-sdk.git"
SDK_COMMIT="a44028555de747a81e2d229589ff0070d5d11876"
SDK_TREE="08eefd9b0e6d6f1697658b8266cd953467b6877e"
DEBUG_SHA256="91350a0954df540dbeb5671f60c155f0d71572fe2496e932cd352c17e5373abf"
RELEASE_SHA256="eb874ded3f50297515b01c470bb2e7db906ed8a4d78227136a81466c22bbf869"

: "${CI_PROJECT_DIR:?CI_PROJECT_DIR is required}"
: "${CI_JOB_TOKEN:?CI_JOB_TOKEN is required for read-only SDK access}"
SDK_DIR="$CI_PROJECT_DIR/.plugin-sdk-source"
if [ -e "$SDK_DIR" ]; then
    echo "SDK source directory already exists; refusing to reuse it" >&2
    exit 1
fi

git init --quiet "$SDK_DIR"
export GIT_CONFIG_COUNT=1
export GIT_CONFIG_KEY_0="http.${SDK_REPOSITORY}.extraHeader"
export GIT_CONFIG_VALUE_0="Authorization: Basic $(printf 'gitlab-ci-token:%s' "$CI_JOB_TOKEN" | base64 | tr -d '\r\n')"
git -C "$SDK_DIR" fetch --quiet --no-tags --depth=1 "$SDK_REPOSITORY" "$SDK_COMMIT"
unset GIT_CONFIG_COUNT GIT_CONFIG_KEY_0 GIT_CONFIG_VALUE_0
git -C "$SDK_DIR" checkout --quiet --detach FETCH_HEAD
[ "$(git -C "$SDK_DIR" rev-parse HEAD)" = "$SDK_COMMIT" ] || {
    echo "SDK commit mismatch" >&2
    exit 1
}
[ "$(git -C "$SDK_DIR" rev-parse 'HEAD^{tree}')" = "$SDK_TREE" ] || {
    echo "SDK tree mismatch" >&2
    exit 1
}

(
    cd "$SDK_DIR"
    ./gradlew --no-daemon --console=plain testDebugUnitTest testReleaseUnitTest assembleDebug assembleRelease
    printf '%s  %s\n' "$DEBUG_SHA256" build/outputs/aar/weartak-plugin-sdk-debug.aar | sha256sum --check --strict
    printf '%s  %s\n' "$RELEASE_SHA256" build/outputs/aar/weartak-plugin-sdk-release.aar | sha256sum --check --strict
    cp build/outputs/aar/weartak-plugin-sdk-debug.aar "$CI_PROJECT_DIR/app/libs/weartak-plugin-sdk-debug.aar"
    cp build/outputs/aar/weartak-plugin-sdk-release.aar "$CI_PROJECT_DIR/app/libs/weartak-plugin-sdk-release.aar"
)
