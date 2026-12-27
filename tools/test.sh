#!/usr/bin/env bash
# Runs every check in tools/test on a plain JVM. No Android SDK needed; takes a few seconds.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$(mktemp -d)"
trap 'rm -r "$OUT"' EXIT
find "$ROOT/app/src/main/java/com/dhruv/lyricmotion/core" "$ROOT/tools/test" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -nowarn -d "$OUT/classes" @"$OUT/sources.txt"
cd "$ROOT"        # LookTest reads the look files
fail=0
for t in "$ROOT"/tools/test/*Test.java; do
  name="$(basename "$t" .java)"
  if java -Dfile.encoding=UTF-8 -cp "$OUT/classes" "$name" > "$OUT/$name.log" 2>&1; then
    echo "ok    $name: $(tail -1 "$OUT/$name.log")"
  else
    echo "FAIL  $name"; tail -15 "$OUT/$name.log"; fail=1
  fi
done
exit $fail
