#!/usr/bin/env bash
# Fetch exactly the Robolectric image used by the unit-test suite.
# Google Cloud's documented Maven Central mirror serves the same artifact.
# SHA-512 values were matched against Maven Central and Google's mirror.
set -euo pipefail

V=14-robolectric-10818077-i7
D="$HOME/.m2/repository/org/robolectric/android-all-instrumented/$V"
F="android-all-instrumented-$V"
mkdir -p "$D"

verify() {
  printf '%s  %s\n' "$1" "$2" | sha512sum -c -
}

for E in pom jar; do
  case "$E" in
    pom) SUM=fb97a3028bb1eb4c4b3d1ab9c23c8b6b245842139f76194afc16afe002a212c2f93baff400a83cb6f35e525d0753e5b13aeda172fbdf0f628b25d21aa4a065d6 ;;
    jar) SUM=7cdc0b1306e7865f1acd25a363073149654caee5b8e278c5ae37ff4724185724eff39f0b0111800b521e640bb28698d9d2e655134a801569a0f07470e7b5f455 ;;
  esac
  DEST="$D/$F.$E"
  PART="$DEST.part"
  if [ -s "$DEST" ] && verify "$SUM" "$DEST"; then
    continue
  fi
  rm -f "$DEST" "$PART"
  OK=false
  for BASE in https://maven-central.storage-download.googleapis.com/maven2 https://repo.maven.apache.org/maven2 https://repo1.maven.org/maven2; do
    U="$BASE/org/robolectric/android-all-instrumented/$V/$F.$E"
    rm -f "$PART"
    if curl -fsSL --connect-timeout 15 --max-time 600 --retry 2 --retry-all-errors --retry-max-time 180 -o "$PART" "$U" &&
       [ -s "$PART" ] && verify "$SUM" "$PART"; then
      mv "$PART" "$DEST"
      OK=true
      break
    fi
    echo "Robolectric $E fetch or verification failed at $BASE" >&2
  done
  if [ "$OK" != true ]; then
    rm -f "$PART"
    echo "Cannot fetch verified Robolectric $E; unit tests cannot run" >&2
    exit 1
  fi
done
