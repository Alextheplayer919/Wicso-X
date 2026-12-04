#!/bin/sh
# Runs a Gradle task and, on failure, turns the real error lines into workflow
# annotations so the reason shows up on the commit / pull request check.
set -u
task="$1"
log="gradle-${task}.log"

set -o pipefail 2>/dev/null || true
./gradlew --no-daemon "$task" 2>&1 | tee "$log"
status=$(($?))

annotate() {
  title="$1"
  while IFS= read -r line; do
    safe=$(printf '%s' "$line" | tr -d '\r' | sed 's/%/%25/g')
    echo "::error title=${title}::${safe}"
  done
}

if [ "$status" -ne 0 ]; then
  # Too long for one annotation, so keep the interesting lines only: messages
  # are capped at 64k and the useful part is never the first 20 lines.
  echo "::group::Errors"
  grep -nE "error:|Error:|FAILED|cannot find symbol|What went wrong|Could not" "$log" \
    | tail -n 40
  echo "::endgroup::"

  # A compact, deduplicated set for the check annotation.
  {
    sed -n '/What went wrong/,/^\*/p' "$log" | grep -vE '^\*|^$|Try:|Run with'
    grep -nE "error:|cannot find symbol|FAILED$" "$log"
  } | head -n 60 | annotate "Gradle ${task}"

  exit "$status"
fi
exit 0
