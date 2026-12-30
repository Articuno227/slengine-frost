#!/usr/bin/env bash
# Desktop JVM recognition-only benchmark; Android wrappers are explicitly stubbed.
set -euo pipefail
export LC_ALL=C
here=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
base=${BASELINE_REV:-ddfe662616724793c9538f7d4b2d124cd8630bd2}
relative=android-app/app/src/main/java/com/slesdrafts/slengine/vision/core/DraftFrameAnalyzer.kt
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
# Kotlin compiler dependencies: use existing local jars or download exact pinned versions from Maven Central.
deps=${KOTLIN_JARS_DIR:-"${XDG_CACHE_HOME:-$HOME/.cache}/frost-recognition-kotlin-2.0.21"}
mkdir -p "$deps"
deps=$(cd -- "$deps" && pwd)
cp=""
while IFS= read -r artifact; do
    f="$deps/${artifact##*/}"
    if [[ ! -s $f ]]; then
        curl --fail --location --silent --show-error --retry 2 "https://repo.maven.apache.org/maven2/$artifact" -o "$work/artifact.jar"
        mv "$work/artifact.jar" "$f"
    fi
    cp="$cp$f:"
done < "$here/compiler-dependencies.txt"

# Keep baseline imports + exact analyzer implementation. Shared data classes are taken from the candidate.
git -C "$repo" show "$base:$relative" | awk '/^package |^import / { print; next } /^class DraftFrameAnalyzer\(/ { analyzer=1; print "" } analyzer { print }' |
    sed 's/DraftFrameAnalyzer/BaselineDraftFrameAnalyzer/g' > "$work/Baseline.kt"
grep -q '^class BaselineDraftFrameAnalyzer(' "$work/Baseline.kt"

cd "$repo/android-app"
src=app/src/main/java/com/slesdrafts/slengine
stdlib="$deps/kotlin-stdlib-2.0.21.jar"
java -version
printf 'Baseline: %s\nCandidate: %s\n' "$(git rev-parse "$base")" "$(git rev-parse HEAD)"
java -Xmx2g -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$stdlib" \
    "$src"/vision/core/*.kt "$src"/vision/ReferenceEngine.kt "$src"/vision/LockFlash.kt "$src"/vision/LiveCaptureSize.kt "$src"/model/BrawlerCatalog.kt "$src"/util/MiniJson.kt \
    app/src/test/java/com/slesdrafts/slengine/vision/TestAssets.kt "$work/Baseline.kt" "$here"/{Models,Matcher,Bench,ChangedBench}.kt \
    -d "$work/bench.jar"
cd app
java -Xms1g -Xmx2g -Djava.awt.headless=true -cp "$work/bench.jar:$stdlib" com.slesdrafts.slengine.vision.core.BenchKt "${1:-10}"
java -Xms1g -Xmx2g -Djava.awt.headless=true -cp "$work/bench.jar:$stdlib" com.slesdrafts.slengine.vision.core.ChangedBenchKt
