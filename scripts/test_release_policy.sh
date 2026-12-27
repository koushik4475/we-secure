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
echo 'Release policy checks passed.'
