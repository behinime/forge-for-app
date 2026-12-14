# Taverna Arena (prova 0.1)

App separata dal Mulligan Trainer: motore Forge (Card-Forge/forge, GPL-3) dentro un guscio WebView.
Package `it.simone.arena`, minSdk 26, largeHeap. Firmata con la stessa chiave del trainer (build-android/mulligan-trainer-release.p12).

Build (cloud, senza Android SDK):
1. Forge: `mvn -DskipTests -pl forge-gui-desktop -am package` (Java 17). Classpath minimo: forge-gui/core/game/ai + guava, commons-lang3/text/math3, tinylog, jgrapht, jheaps, apfloat, xstream, xmlpull, mxparser, slf4j-api, gson, sentry (servono a runtime). Niente netty/jetty/jupnp.
2. `javac --release 17` di src/engine (ArenaGui = IGuiBase senza grafica, SimRunner) e src/android contro android-all-14 robolectric.
3. d8 (r8 8.7.18 da dl.google.com) `--release --min-api 26 --lib android-all.jar` -> classes.dex + classes2.dex.
4. assets/res.zip = res minimo di Forge (editions, tokenscripts, ai, formats, blockdata, setlookup, lists, defaults, languages en-US/it-IT, cardsfolder/cardsfolder.zip). Estratto in filesDir/forge al primo avvio.
5. build_apk.py (manifest binario, dex multipli) + Sign.java (apksig v2).

Preferenze Forge scritte al primo avvio: DECKGEN_CARDBASED=false, UI_LANGUAGE=it-IT.

## Licenza
Questo modulo fa parte di un fork di Forge ed è distribuito sotto GPL-3 come il resto del progetto (vedi LICENSE nella radice).
Non contiene chiavi di firma: la chiave resta fuori dal repository.
