#!/usr/bin/env bash
set -euo pipefail

mode="${1:-}"
tag="${GITHUB_REF_NAME:-}"
repo="${GITHUB_REPOSITORY:-koushik4475/we-secure}"
api="repos/$repo/releases/latest"
apk="build/app/outputs/flutter-apk/app-release.apk"
sha="$apk.sha256"
previous="${RUNNER_TEMP:-/tmp}/we-secure-previous.apk"

fail() { echo "::error::$*" >&2; exit 1; }
[[ "$repo" == koushik4475/we-secure ]] || fail 'Unexpected repository'
[[ "$tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+\+[1-9][0-9]*$ ]] || fail 'Invalid release tag'

main_commit() { git ls-remote origin refs/heads/main | awk '{print $1}'; }
assert_current_main() {
  local tag_commit main
  tag_commit="$(git rev-parse "$tag^{commit}")"
  main="$(main_commit)"
  [[ -n "$main" && "$tag_commit" == "$GITHUB_SHA" && "$main" == "$GITHUB_SHA" ]] || fail 'Tag, event SHA and current main differ'
}
build_tools() {
  local dir
  dir="$(find "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
  if [[ -f "$dir/apksigner.bat" && -f "$dir/aapt.exe" ]]; then
    AAPT="$dir/aapt.exe"
    APKSIGNER="$dir/apksigner.bat"
    return
  fi
  [[ -x "$dir/apksigner" && -x "$dir/aapt" ]] || fail 'Android build tools unavailable'
  AAPT="$dir/aapt"
  APKSIGNER="$dir/apksigner"
}
package_line() { "$AAPT" dump badging "$1" | sed -n 's/^package: \(.*\)$/\1/p' | head -1; }
field() { sed -n "s/.*[[:space:]]$2='\([^']*\)'.*/\1/p" <<< " $1"; }
signer() {
  local out
  if ! out="$("$APKSIGNER" verify --print-certs "$1" 2>&1)"; then
    echo "::error::apksigner output: $out" >&2
    fail 'Invalid APK signature'
  fi
  local digests
  digests="$(printf '%s\n' "$out" | sed -nE '/SourceStamp/!s/.*SHA-256 digest:[[:space:]]*([0-9a-fA-F]{64}).*/\1/p' | tr '[:upper:]' '[:lower:]' | sort)"
  if [[ -z "$digests" ]]; then
    echo "::error::apksigner ($APKSIGNER) output had no signer SHA-256 digest: $out" >&2
  fi
  printf '%s\n' "$digests"
}
assert_release_absent() {
  local status encoded_tag
  encoded_tag="${tag/+/%2B}"
  status="$(curl --silent --show-error -o /dev/null -w '%{http_code}' --max-time 10 \
    -H "Authorization: Bearer ${GH_TOKEN:?GH_TOKEN required}" \
    "https://api.github.com/repos/$repo/releases/tags/$encoded_tag")"
  [[ "$status" == 404 ]] || fail "Expected release tag to be absent (HTTP $status)"
}

if [[ "$OSTYPE" == msys* ]]; then
  jq() { command jq -b "$@"; }
  RUNNER_TEMP="$(cygpath -m "$RUNNER_TEMP")"
  previous="$RUNNER_TEMP/we-secure-previous.apk"
  ANDROID_HOME="$(cygpath -u "$ANDROID_HOME")"
fi

case "$mode" in
  preflight)
    assert_current_main
    version="$(sed -n 's/^version: //p' pubspec.yaml | head -1)"
    [[ "$tag" == "v$version" ]] || fail 'Tag does not match pubspec version'
    assert_release_absent
    latest="$(gh api "$api")" || fail 'No previous stable release; establish continuity manually'
    [[ "$(jq -r '.draft,.prerelease' <<< "$latest")" == $'false\nfalse' ]] || fail 'Previous release is not stable'
    old_tag="$(jq -r '.tag_name' <<< "$latest")"
    [[ "$old_tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+\+[1-9][0-9]*$ ]] || fail 'Invalid previous tag'
    old_build="${old_tag##*+}"
    new_build="${tag##*+}"
    (( new_build > old_build )) || fail 'Build number must increase'
    old_name="${old_tag#v}"; old_name="${old_name%+*}"
    new_name="${tag#v}"; new_name="${new_name%+*}"
    [[ "$(printf '%s\n%s\n' "$old_name" "$new_name" | sort -V | tail -1)" == "$new_name" ]] || fail 'Version name went backwards'
    [[ "$(jq -r '[.assets[] | select(.name=="app-release.apk")] | length' <<< "$latest")" == 1 ]] || fail 'Previous APK missing or duplicated'
    [[ "$(jq -r '[.assets[] | select(.name=="app-release.apk.sha256")] | length' <<< "$latest")" == 1 ]] || fail 'Previous checksum missing or duplicated'
    gh release download "$old_tag" --pattern app-release.apk --pattern app-release.apk.sha256 --dir "${RUNNER_TEMP:-/tmp}" --clobber >/dev/null
    (cd "${RUNNER_TEMP:-/tmp}" && sha256sum --check app-release.apk.sha256) || fail 'Previous APK checksum mismatch'
    mv "${RUNNER_TEMP:-/tmp}/app-release.apk" "$previous"
    build_tools
    previous_package_line="$(package_line "$previous")"
    previous_package="$(field "$previous_package_line" name)"
    [[ "$previous_package" == com.koushik4475.we_secure ]] || fail "Previous package differs: '$previous_package' ($previous_package_line)"
    [[ "$(field "$(package_line "$previous")" versionCode)" == "$old_build" ]] || fail 'Previous APK version differs from tag'
    [[ -n "$(signer "$previous")" ]] || fail 'Previous signer unavailable'
    ;;
  built)
    assert_current_main
    [[ -f "$apk" && -f "$previous" ]] || fail 'APK or previous APK missing'
    build_tools
    line="$(package_line "$apk")"
    [[ "$(field "$line" name)" == com.koushik4475.we_secure ]] || fail 'Package ID changed'
    [[ "$(field "$line" versionCode)" == "${tag##*+}" ]] || fail 'APK versionCode differs from tag'
    expected_name="${tag#v}"; expected_name="${expected_name%+*}"
    [[ "$(field "$line" versionName)" == "$expected_name" ]] || fail 'APK versionName differs from tag'
    [[ "$(signer "$apk")" == "$(signer "$previous")" ]] || fail 'Signing certificate changed'
    [[ "$("$AAPT" dump badging "$apk" | sed -n "s/^sdkVersion:'\([^']*\)'.*/\1/p" | head -1)" -le 29 ]] || fail 'Minimum SDK excludes supported API 29'
    unzip -Z1 "$apk" | grep '^lib/arm64-v8a/' >/dev/null || fail 'arm64 ABI missing'
    (cd "$(dirname "$apk")" && sha256sum app-release.apk > app-release.apk.sha256)
    ;;
  prepublish)
    assert_current_main
    assert_release_absent
    (cd "$(dirname "$apk")" && sha256sum --check app-release.apk.sha256) || fail 'Checksum changed'
    ;;
  published)
    latest="$(gh api "$api")" || fail 'Latest release endpoint unavailable'
    [[ "$(jq -r '.tag_name' <<< "$latest")" == "$tag" ]] || fail 'Latest release does not expose new tag'
    [[ "$(jq -r '.draft,.prerelease' <<< "$latest")" == $'false\nfalse' ]] || fail 'Published release is not stable'
    [[ "$(jq -r '[.assets[] | select(.name=="app-release.apk")] | length' <<< "$latest")" == 1 ]] || fail 'Published APK missing'
    [[ "$(jq -r '[.assets[] | select(.name=="app-release.apk.sha256")] | length' <<< "$latest")" == 1 ]] || fail 'Published checksum missing'
    remote_tag_commit="$(git ls-remote origin "refs/tags/$tag^{}" | awk '{print $1}')"
    if [[ -z "$remote_tag_commit" ]]; then
      remote_tag_commit="$(git ls-remote origin "refs/tags/$tag" | awk '{print $1}')"
    fi
    [[ "$remote_tag_commit" == "$GITHUB_SHA" ]] || fail 'Published tag points elsewhere'
    mkdir -p "${RUNNER_TEMP:-/tmp}/published"
    for name in app-release.apk app-release.apk.sha256; do
      url="$(jq -r --arg name "$name" '.assets[] | select(.name==$name) | .browser_download_url' <<< "$latest")"
      [[ "$url" == "https://github.com/$repo/releases/download/${tag/+/%2B}/$name" ]] || fail 'Unexpected published asset URL'
      curl --fail --silent --show-error --location --max-time 60 "$url" -o "${RUNNER_TEMP:-/tmp}/published/$name"
    done
    (cd "${RUNNER_TEMP:-/tmp}/published" && sha256sum --check app-release.apk.sha256) || fail 'Published checksum mismatch'
    cmp "$apk" "${RUNNER_TEMP:-/tmp}/published/app-release.apk" || fail 'Published APK bytes differ'
    cmp "$sha" "${RUNNER_TEMP:-/tmp}/published/app-release.apk.sha256" || fail 'Published checksum bytes differ'
    ;;
  *) fail 'Expected preflight, built, prepublish or published' ;;
esac
