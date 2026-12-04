#!/bin/sh
# Runs a Gradle task, and on failure turns the real error lines into workflow
# annotations so the reason shows up on the commit / pull request check.
set -u
task="$1"
log="gradle-${task}.log"

./gradlew --no-daemon "$task" 2>&1 | tee "$log"
status=$(($?))

if [ "$status" -ne 0 ]; then
  # The "What went wrong" block and the failing test names, not the task list.
  sed -n '/What went wrong/,/^\*/p' "$log" \
    | grep -vE '^\*|^$|Try:|Run with' \
    | head -n 8 \
    | while IFS= read -r line; do
        safe=$(printf '%s' "$line" | tr -d '\r' | sed 's/%/%25/g')
        echo "::error title=Gradle ${task}::${safe}"
      done
  # javac puts the file, the missing symbol and its location on following lines.
  grep -A3 "error:" "$log" \
    | grep -E "error:|symbol:|location:" \
    | head -n 20 \
    | while IFS= read -r line; do
        safe=$(printf '%s' "$line" | tr -d '\r' | sed 's/%/%25/g')
        echo "::error title=Compiler::${safe}"
      done
  grep -E "FAILED$" "$log" | head -n 10 \
    | while IFS= read -r line; do
        safe=$(printf '%s' "$line" | tr -d '\r' | sed 's/%/%25/g')
        echo "::error title=Gradle ${task}::${safe}"
      done
  exit "$status"
fi
exit 0
