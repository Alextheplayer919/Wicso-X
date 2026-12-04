#!/bin/sh
# Runs a Gradle task, and on failure turns the trace into workflow annotations
# so the reason shows up directly on the pull request / commit check.
set -u
task="$1"
log="gradle-${task}.log"

./gradlew --no-daemon "$task" 2>&1 | tee "$log"
status=$(($?))

if [ "$status" -ne 0 ] || grep -q "FAILED\|error:" "$log"; then
  grep -E "error:|FAILED|What went wrong|Could not|Caused by|^> " "$log" \
    | head -n 25 \
    | while IFS= read -r line; do
        safe=$(printf '%s' "$line" | tr -d '\r' | sed 's/%/%25/g')
        echo "::error title=Gradle ${task}::${safe}"
      done
fi

if [ "$status" -ne 0 ]; then
  echo "::error title=Gradle ${task}::The task failed, see the annotations above."
  exit "$status"
fi
exit 0
