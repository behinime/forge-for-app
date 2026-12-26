#!/bin/bash
# Builds Taverna Arena APK. Usage: build.sh VERSION_CODE VERSION_NAME OUT.apk
set -e
A=/home/user/arena
CPF=$(cat /tmp/claude-0/cpfull.txt); CPM=$(cat /tmp/claude-0/cpmin.txt)
cd $A
rm -rf build/cls build/dex build/app.jar; mkdir -p build/cls build/dex
javac -nowarn --release 17 -cp "$CPF" -d build/cls engine/src/it/simone/forgearena/*.java
javac -nowarn --release 17 -cp "tools/android-all.jar:build/cls:$CPF" -d build/cls apk/src/it/simone/arena/MainActivity.java
(cd build/cls && jar cf ../app.jar .)
java -Xmx6g -cp tools/r8.jar com.android.tools.r8.D8 --release --min-api 26 --lib tools/android-all.jar --output build/dex build/app.jar $(echo $CPM | tr ':' ' ') 2>&1 | grep -iE "^error" || true
rm -rf apk/dex apk/assets/web apk/javares; mkdir -p apk/javares; cp $(dirname $(readlink -f engine))/../forge-ai/src/main/resources/*.txt apk/javares/; test -f apk/assets/invio.txt || { echo "manca apk/assets/invio.txt (indirizzo a cui inviare i dati)"; exit 1; }; cp -r build/dex apk/dex; mkdir -p apk/assets/web; cp web/index.html web/app.css web/app.js web/sample-decks.js web/meta-decks.js apk/assets/web/
cd apk && VERSION_CODE=$1 VERSION_NAME=$2 python3 build_apk.py $A/build/unsigned.apk
cd $A && java --add-exports java.base/sun.security.x509=ALL-UNNAMED -cp tools/apksig.jar:build/signcls Sign /mnt/project-files/mulligan-trainer/build-android/mulligan-trainer-release.p12 "$(cat /mnt/project-files/mulligan-trainer/build-android/keystore-password.txt)" mulligan build/unsigned.apk "$3" 2>&1 | grep -v Picked
