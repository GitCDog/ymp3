# YT zu MP3 – native Android-App

Native Android-App (Kotlin/Jetpack Compose), die einen YouTube-Link direkt
auf dem Handy in eine MP3-Datei umwandelt und in einem selbst gewählten
Ordner speichert. Kein Server, kein Termux – läuft komplett lokal in der App.

## Funktionsweise

1. Screenshot der Songliste über **Teilen** an "YT zu MP3" schicken oder in der App
   auf **Screenshot wählen** tippen. Einzelne Songs oder Links gehen auch von Hand.
2. Die Songs erscheinen als Liste mit Checkbox. Bereits geladene sind markiert und
   werden übersprungen ("Trotzdem laden" erzwingt es).
3. **Songs laden**: erst werden alle YouTube-Links gesucht (YouTube Music zuerst),
   dann alle Lieder gleichzeitig geladen und in MP3 (320 kbit/s) umgewandelt.
4. Einmal den Ordner **Music** wählen: russische Titel (kyrillisch) landen in
   `Music/russ`, alle anderen in `Music/Kiz`.
5. Der Tab **Verlauf** zeigt alles, was je geladen wurde.

Die Texterkennung läuft auf dem Handy: ML Kit für lateinische Schrift, Tesseract
für Kyrillisch.

## Warum kein Play Store?

YouTube-Downloader verstoßen gegen die Play-Store-Richtlinien (aus dem
gleichen Grund ist z. B. auch NewPipe nicht im Play Store). Die App wird
daher als APK zum manuellen Installieren ("Sideloading") bereitgestellt.

## APK bekommen und installieren

1. Im GitHub-Repo unter **Actions → Android Build** den neuesten
   (grünen) Workflow-Lauf öffnen.
2. Unter "Artifacts" **`ymp3-debug-apk`** herunterladen und entpacken –
   enthält `app-debug.apk`.
3. Die APK aufs Handy übertragen (z. B. per Cloud-Speicher, USB-Kabel oder
   `adb install app-debug.apk`).
4. Beim ersten Öffnen fragt Android nach der Erlaubnis, Apps aus dieser
   Quelle zu installieren ("Unbekannte Quellen") – zustimmen und
   installieren.

## Lokal selbst bauen (optional)

```sh
cd android
./gradlew assembleDebug
# APK liegt danach unter app/build/outputs/apk/debug/app-debug.apk
```

Benötigt Android SDK (compileSdk 34) und JDK 17.

## Technischer Aufbau

- `ui/DownloadScreen.kt` – Oberfläche (Liste, Verlauf), `MainActivity` – Teilen-Funktion.
- `ocr/` und `util/SongParser.kt` – Screenshot lesen, Titel und Künstler zuordnen.
- `extractor/Extraction.kt` – Suche und Audio-Stream (NewPipeExtractor).
- `YtDownloadService.kt` – Foreground-Service: Links suchen, parallel in Stücken laden
  (sonst drosselt YouTube), bei HTTP 403 neuen Link holen, umwandeln, speichern.
- `DownloadHistory.kt` – Verlauf, ergänzt aus den MP3s im Zielordner.
