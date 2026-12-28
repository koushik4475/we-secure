#!/usr/bin/env bash
set -euo pipefail

workflow=.github/workflows/ci.yml
gradle=android/app/build.gradle.kts
guard=scripts/release_guard.sh

grep -Fq 'contents: read' "$workflow"
grep -Fq 'environment: production' "$workflow"
grep -Fq "if: github.event_name == 'push' && startsWith(github.ref, 'refs/tags/v')" "$workflow"
grep -Fq 'signingConfig = signingConfigs.getByName("release")' "$gradle"
! grep -Fq 'signingConfigs.getByName("debug")' "$gradle"

awk '
  /^  validate:/ {validate=1; next}
  /^  release:/ {validate=0}
  validate && /ANDROID_KEYSTORE|secrets\./ {exit 1}
' "$workflow" || { echo 'Validation job accesses signing secrets' >&2; exit 1; }

for guard_text in 'assert_current_main' 'sha256sum --check' 'signer "$apk"' 'cmp "$apk"' 'gh api "$api"'; do
  grep -Fq "$guard_text" "$guard" || { echo "Missing release guard: $guard_text" >&2; exit 1; }
done

bash -n "$guard"

tmp_dir="$(mktemp -d)"
trap 'rm -rf "$tmp_dir"' EXIT

assert_eq() {
  local label="$1" actual="$2" expected="$3"
  if [[ "$actual" != "$expected" ]]; then
    echo "FAIL [$label]: expected '$expected', got '$actual'" >&2
    exit 1
  fi
}

assert_fail() {
  local label="$1" expected_msg="$2"
  shift 2
  local output status=0
  output="$("$@" 2>&1)" || status=$?
  if [[ "$status" -eq 0 ]]; then
    echo "FAIL [$label]: expected non-zero exit, got 0 (output: $output)" >&2
    exit 1
  fi
  if [[ -n "$expected_msg" ]] && ! grep -Fq "$expected_msg" <<< "$output"; then
    echo "FAIL [$label]: expected '$expected_msg' in output, got: $output" >&2
    exit 1
  fi
}

# Extract helper functions directly from release_guard.sh so behavioral tests
# exercise the live implementation rather than a reimplementation.
sed -n \
  -e '/^fail()/p' \
  -e '/^package_line()/p' \
  -e '/^field()/p' \
  -e '/^signer()/,/^}/p' \
  "$guard" > "$tmp_dir/guard_helpers.sh"
bash -n "$tmp_dir/guard_helpers.sh"
for fn in fail package_line field signer; do
  grep -Fq "${fn}()" "$tmp_dir/guard_helpers.sh" || { echo "Failed to extract $fn from $guard" >&2; exit 1; }
done
# shellcheck source=/dev/null
source "$tmp_dir/guard_helpers.sh"

# Behavioral unit tests for package_line() and field() against realistic aapt dump badging output.
mock_aapt_ok="$tmp_dir/aapt_ok"
cat > "$mock_aapt_ok" <<'EOF'
#!/usr/bin/env bash
cat <<'OUT'
package: name='com.koushik4475.we_secure' versionCode='5' versionName='1.0.0' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
sdkVersion:'29'
targetSdkVersion:'35'
uses-permission: name='android.permission.INTERNET'
uses-permission: name='android.permission.REQUEST_INSTALL_PACKAGES'
native-code: 'arm64-v8a'
OUT
EOF
chmod +x "$mock_aapt_ok"

AAPT="$mock_aapt_ok"
pkg_line="$(package_line "$tmp_dir/dummy.apk")"
assert_eq "field name ignores compileSdkVersionCodename" "$(field "$pkg_line" name)" "com.koushik4475.we_secure"
assert_eq "field versionCode ignores platformBuildVersionCode" "$(field "$pkg_line" versionCode)" "5"
assert_eq "field versionName ignores platformBuildVersionName" "$(field "$pkg_line" versionName)" "1.0.0"
assert_eq "field compileSdkVersionCodename" "$(field "$pkg_line" compileSdkVersionCodename)" "15"
assert_eq "field platformBuildVersionCode" "$(field "$pkg_line" platformBuildVersionCode)" "35"
assert_eq "field platformBuildVersionName" "$(field "$pkg_line" platformBuildVersionName)" "15"
assert_eq "field missing key returns empty" "$(field "$pkg_line" nonExistent)" ""

reordered_line="compileSdkVersionCodename='15' platformBuildVersionName='15' platformBuildVersionCode='35' name='com.koushik4475.we_secure' versionCode='12' versionName='2.1.0'"
assert_eq "reordered field name" "$(field "$reordered_line" name)" "com.koushik4475.we_secure"
assert_eq "reordered field versionCode" "$(field "$reordered_line" versionCode)" "12"
assert_eq "reordered field versionName" "$(field "$reordered_line" versionName)" "2.1.0"

# Behavioral unit tests for signer() against realistic apksigner verify --print-certs output.
mock_apksigner_single="$tmp_dir/apksigner_single"
cat > "$mock_apksigner_single" <<'EOF'
#!/usr/bin/env bash
cat <<'OUT'
Verifies
Verified using v1 scheme (JAR signing): false
Verified using v2 scheme (APK Signature Scheme v2): true
Verified using v3 scheme (APK Signature Scheme v3): true
Verified using v4 scheme (APK Signature Scheme v4): false
Verified for SourceStamp: true
Number of signers: 1
Signer #1 certificate DN: CN=We-Secure, OU=Release, O=koushik4475
Signer #1 certificate SHA-256 digest: A1B2C3D4E5F60718293A4B5C6D7E8F90112233445566778899AABBCCDDEEFF00
Signer #1 certificate SHA-1 digest: 0123456789ABCDEF0123456789ABCDEF01234567
Signer #1 certificate MD5 digest: 0123456789ABCDEF0123456789ABCDEF
SourceStamp Signer certificate DN: CN=SourceStamp
SourceStamp Signer certificate SHA-256 digest: FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF
OUT
EOF
chmod +x "$mock_apksigner_single"

APKSIGNER="$mock_apksigner_single"
assert_eq \
  "signer lowercases uppercase hex and ignores SourceStamp" \
  "$(signer "$tmp_dir/dummy.apk")" \
  "a1b2c3d4e5f60718293a4b5c6d7e8f90112233445566778899aabbccddeeff00"

mock_apksigner_multi="$tmp_dir/apksigner_multi"
cat > "$mock_apksigner_multi" <<'EOF'
#!/usr/bin/env bash
cat <<'OUT'
Verifies
Signer #1 certificate SHA-256 digest: BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB
Signer #2 certificate SHA-256 digest: aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
SourceStamp Signer certificate SHA-256 digest: CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC
OUT
EOF
chmod +x "$mock_apksigner_multi"

APKSIGNER="$mock_apksigner_multi"
assert_eq \
  "signer sorts and normalizes multiple signers without SourceStamp" \
  "$(signer "$tmp_dir/dummy.apk")" \
  $'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\nbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb'

mock_apksigner_fail="$tmp_dir/apksigner_fail"
cat > "$mock_apksigner_fail" <<'EOF'
#!/usr/bin/env bash
echo "DOES NOT VERIFY" >&2
echo "ERROR: JAR signature digest did not verify" >&2
exit 1
EOF
chmod +x "$mock_apksigner_fail"

APKSIGNER="$mock_apksigner_fail"
assert_fail "signer rejects invalid signature" "Invalid APK signature" signer "$tmp_dir/dummy.apk"

mock_apksigner_empty="$tmp_dir/apksigner_empty"
cat > "$mock_apksigner_empty" <<'EOF'
#!/usr/bin/env bash
cat <<'OUT'
Verifies
SourceStamp Signer certificate SHA-256 digest: FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF
OUT
EOF
chmod +x "$mock_apksigner_empty"

APKSIGNER="$mock_apksigner_empty"
empty_digest="$(signer "$tmp_dir/dummy.apk" 2>"$tmp_dir/signer_empty.err")"
assert_eq "signer returns empty when only SourceStamp is present" "$empty_digest" ""
grep -Fq "had no signer SHA-256 digest" "$tmp_dir/signer_empty.err"

# T18: Behavioral tag/version continuity and APK identity checks via release_guard.sh.
t18_dir="$tmp_dir/t18"
mkdir -p "$t18_dir/bin" "$t18_dir/sdk/build-tools/35.0.0" "$t18_dir/work/build/app/outputs/flutter-apk" "$t18_dir/temp"
guard_abs="$(cd "$(dirname "$guard")" && pwd)/$(basename "$guard")"

cat > "$t18_dir/bin/git" <<'EOF'
#!/usr/bin/env bash
case "${1:-}" in
  rev-parse) echo "${MOCK_TAG_SHA:-deadbeefdeadbeefdeadbeefdeadbeefdeadbeef}" ;;
  ls-remote) echo "${MOCK_MAIN_SHA:-deadbeefdeadbeefdeadbeefdeadbeefdeadbeef}	refs/heads/main" ;;
  *) exit 1 ;;
esac
EOF

cat > "$t18_dir/bin/curl" <<'EOF'
#!/usr/bin/env bash
if [[ "$*" == *"%{http_code}"* ]]; then
  printf '%s' "${MOCK_TAG_HTTP:-404}"
fi
EOF

cat > "$t18_dir/bin/jq" <<'EOF'
#!/usr/bin/env bash
cat >/dev/null
expr=""
for arg in "$@"; do
  case "$arg" in
    -b|-r|-e) ;;
    *) expr="$arg"; break ;;
  esac
done
case "$expr" in
  ".draft,.prerelease") printf 'false\nfalse\n' ;;
  ".tag_name") printf '%s\n' "${MOCK_PREV_TAG:-v1.0.0+4}" ;;
  '[.assets[] | select(.name=="app-release.apk")] | length') printf '1\n' ;;
  '[.assets[] | select(.name=="app-release.apk.sha256")] | length') printf '1\n' ;;
  *) echo "Unexpected jq expression: $expr" >&2; exit 1 ;;
esac
EOF

cat > "$t18_dir/bin/gh" <<'EOF'
#!/usr/bin/env bash
case "${1:-} ${2:-}" in
  "api "*)
    echo '{"tag_name":"'"${MOCK_PREV_TAG:-v1.0.0+4}"'"}'
    ;;
  "release download")
    dir=""
    while [[ $# -gt 0 ]]; do
      if [[ "$1" == "--dir" ]]; then dir="$2"; shift 2; else shift; fi
    done
    printf 'previous-apk-bytes-%s\n' "${MOCK_PREV_TAG:-v1.0.0+4}" > "$dir/app-release.apk"
    (cd "$dir" && sha256sum app-release.apk > app-release.apk.sha256)
    ;;
  *) echo "Unexpected gh invocation: $*" >&2; exit 1 ;;
esac
EOF

cat > "$t18_dir/bin/unzip" <<'EOF'
#!/usr/bin/env bash
printf 'lib/arm64-v8a/libapp.so\nclasses.dex\n'
EOF

cat > "$t18_dir/sdk/build-tools/35.0.0/aapt" <<'EOF'
#!/usr/bin/env bash
target="${3:-}"
if [[ "$target" == *we-secure-previous.apk ]]; then
  cat <<OUT
package: name='${MOCK_OLD_PKG:-com.koushik4475.we_secure}' versionCode='${MOCK_OLD_CODE:-4}' versionName='${MOCK_OLD_NAME:-1.0.0}' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
sdkVersion:'29'
OUT
else
  cat <<OUT
package: name='${MOCK_NEW_PKG:-com.koushik4475.we_secure}' versionCode='${MOCK_NEW_CODE:-5}' versionName='${MOCK_NEW_NAME:-1.0.0}' platformBuildVersionName='15' platformBuildVersionCode='35' compileSdkVersion='35' compileSdkVersionCodename='15'
sdkVersion:'${MOCK_MIN_SDK:-29}'
OUT
fi
EOF

cat > "$t18_dir/sdk/build-tools/35.0.0/apksigner" <<'EOF'
#!/usr/bin/env bash
target="${3:-}"
if [[ "$target" == *we-secure-previous.apk ]]; then
  digest="${MOCK_OLD_SIGNER:-A1B2C3D4E5F60718293A4B5C6D7E8F90112233445566778899AABBCCDDEEFF00}"
else
  digest="${MOCK_NEW_SIGNER:-a1b2c3d4e5f60718293a4b5c6d7e8f90112233445566778899aabbccddeeff00}"
fi
cat <<OUT
Verifies
Signer #1 certificate SHA-256 digest: $digest
SourceStamp Signer certificate SHA-256 digest: FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF
OUT
EOF

chmod +x "$t18_dir"/bin/* "$t18_dir"/sdk/build-tools/35.0.0/*
printf 'new-apk-bytes-v1.0.0+5\n' > "$t18_dir/work/build/app/outputs/flutter-apk/app-release.apk"

run_t18() {
  local mode="$1"
  shift
  (
    cd "$t18_dir/work"
    export PATH="$t18_dir/bin:$PATH"
    export ANDROID_HOME="$t18_dir/sdk"
    export RUNNER_TEMP="$t18_dir/temp"
    export GITHUB_REPOSITORY="koushik4475/we-secure"
    export GITHUB_SHA="deadbeefdeadbeefdeadbeefdeadbeefdeadbeef"
    export GH_TOKEN="test-token"
    for kv in "$@"; do
      export "${kv?}"
    done
    bash "$guard_abs" "$mode"
  )
}

printf 'name: we_secure\nversion: 1.0.0+5\n' > "$t18_dir/work/pubspec.yaml"

assert_fail "T18 invalid tag without v prefix" "Invalid release tag" \
  run_t18 preflight GITHUB_REF_NAME="1.0.0+5"
assert_fail "T18 invalid tag with build zero" "Invalid release tag" \
  run_t18 preflight GITHUB_REF_NAME="v1.0.0+0"
assert_fail "T18 tag/pubspec mismatch" "Tag does not match pubspec version" \
  run_t18 preflight GITHUB_REF_NAME="v1.0.0+6"
assert_fail "T18 main commit mismatch" "Tag, event SHA and current main differ" \
  run_t18 preflight GITHUB_REF_NAME="v1.0.0+5" MOCK_MAIN_SHA="0000000000000000000000000000000000000000"
assert_fail "T18 non-increasing build number" "Build number must increase" \
  run_t18 preflight GITHUB_REF_NAME="v1.0.0+5" MOCK_PREV_TAG="v1.0.0+5" MOCK_OLD_CODE="5"

printf 'name: we_secure\nversion: 1.0.9+5\n' > "$t18_dir/work/pubspec.yaml"
assert_fail "T18 version name regression" "Version name went backwards" \
  run_t18 preflight GITHUB_REF_NAME="v1.0.9+5" MOCK_PREV_TAG="v1.1.0+4" MOCK_OLD_CODE="4"

printf 'name: we_secure\nversion: 1.0.0+5\n' > "$t18_dir/work/pubspec.yaml"
run_t18 preflight GITHUB_REF_NAME="v1.0.0+5" MOCK_PREV_TAG="v1.0.0+4" MOCK_OLD_CODE="4"
run_t18 built GITHUB_REF_NAME="v1.0.0+5" MOCK_NEW_CODE="5" MOCK_NEW_NAME="1.0.0"
(cd "$t18_dir/work/build/app/outputs/flutter-apk" && sha256sum --check app-release.apk.sha256 >/dev/null)

assert_fail "T18 built rejects signer change" "Signing certificate changed" \
  run_t18 built GITHUB_REF_NAME="v1.0.0+5" MOCK_NEW_SIGNER="0000000000000000000000000000000000000000000000000000000000000000"
assert_fail "T18 built rejects versionCode mismatch" "APK versionCode differs from tag" \
  run_t18 built GITHUB_REF_NAME="v1.0.0+5" MOCK_NEW_CODE="4"
assert_fail "T18 built rejects versionName mismatch" "APK versionName differs from tag" \
  run_t18 built GITHUB_REF_NAME="v1.0.0+5" MOCK_NEW_NAME="1.0.1"

echo 'Release policy checks passed.'
