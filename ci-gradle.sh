#!/bin/sh
# Runs a Gradle task and, on failure, publishes the raw error block so the
# reason is readable from the check annotation (the full log is not fetchable
# from every environment).
set -u
task="$1"
log="gradle-${task}.log"

set -o pipefail 2>/dev/null || true
./gradlew --no-daemon "$task" 2>&1 | tee "$log"
status=$(($?))

if [ "$status" -ne 0 ]; then
  echo "::group::Compiler errors"
  grep -nE -A4 "error:" "$log" | head -n 80 || true
  echo "::endgroup::"

  # One annotation per line, in order, so the earliest ones survive the cap.
  grep -nE -A4 "error:" "$log" | head -n 40 \
    | while IFS= read -r line; do
        safe=$(printf '%s' "$line" | tr -d '\r' | sed 's/%/%25/g')
        echo "::error title=javac::${safe}"
      done

  if ! grep -q "error:" "$log"; then
    sed -n '/What went wrong/,/^\*/p' "$log" | grep -vE '^\*|^$' | head -n 10 \
      | while IFS= read -r line; do
          safe=$(printf '%s' "$line" | tr -d '\r' | sed 's/%/%25/g')
          echo "::error title=Gradle ${task}::${safe}"
        done
    grep -E "FAILED$" "$log" | head -n 10 \
      | while IFS= read -r line; do
          safe=$(printf '%s' "$line" | tr -d '\r' | sed 's/%/%25/g')
          echo "::error title=Gradle ${task}::${safe}"
        done
  fi
  exit "$status"
fi
exit 0
