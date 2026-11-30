#!/bin/sh
# Genera gli screenshot reali dell'interfaccia (Robolectric) in app/build/screens
set -e
cd "$(dirname "$0")/.."
JH=$(dirname "$(dirname "$(readlink -f "$(which javac)")")")
mkdir -p app/build/demo-native
g++ -O2 -shared -fPIC -std=c++17 -I"$JH/include" -I"$JH/include/linux" app/src/test/native/demo_stub.cpp -o app/build/demo-native/libradiosdr.so
# immagine di Android per Robolectric (usata offline)
for J in android-all-instrumented-14-robolectric-10818077-i7.jar android-all-instrumented-15-robolectric-12650502-i7.jar; do
mkdir -p app/build/robolectric-deps
  V=$(echo "$J" | sed 's/android-all-instrumented-//; s/.jar$//')
  [ -f app/build/robolectric-deps/$J ] || curl -sSL -o app/build/robolectric-deps/$J \
    https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented/$V/$J
done
./gradlew testDebugUnitTest --tests 'it.radiosdr.ScreenshotTest' "$@"
