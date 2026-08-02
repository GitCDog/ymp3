# YT zu MP3 – native Android-App

Native Android-App (Kotlin/Jetpack Compose), die einen YouTube-Link direkt
auf dem Handy in eine MP3-Datei umwandelt und in einem selbst gewählten
Ordner speichert. Kein Server, kein Termux – läuft komplett lokal in der App.

## Funktionsweise

- **Link-Eingabe:** entweder über den **Teilen**-Button in der YouTube-App
  ("Teilen" → "YT zu MP3" auswählen) oder manuell ins Textfeld einfügen.
- **Ordner-Auswahl:** Dropdown mit zuletzt benutzten Ordnern. Über
  "+ Ordner hinzufügen ..." öffnet sich der normale Android-Ordner-Dialog;
  einmal gewählte Ordner bleiben dauerhaft im Dropdown.
- **Download:** Audiospur wird direkt von YouTube geladen (über
  [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), die
  gleiche Bibliothek, die auch die NewPipe-App nutzt) und mit `ffmpeg-kit`
  zu MP3 (320 kbps) umgewandelt. Läuft als Foreground-Service mit
  Fortschritts-Benachrichtigung, übersteht also auch, wenn die App in den
  Hintergrund tippt.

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

- `MainActivity` + `ui/DownloadScreen.kt` – Compose-UI, empfängt Links auch
  über `ACTION_SEND` (Teilen-Funktion).
- `extractor/AppDownloader.kt` – HTTP-Anbindung (OkHttp) für
  NewPipeExtractor.
- `extractor/Extraction.kt` – löst einen YouTube-Link in Titel +
  Audio-Stream auf.
- `YtDownloadService.kt` – Foreground-Service: lädt die Audiospur herunter,
  wandelt sie mit ffmpeg-kit in MP3 um und schreibt sie über die
  Storage-Access-Framework-Ordnerberechtigung in den gewählten Ordner.
- `util/FolderStore.kt` – merkt sich ausgewählte Ordner (persistente
  URI-Berechtigungen) für das Dropdown.
- `util/TitleSanitizer.kt` – räumt typisches Rauschen aus YouTube-Titeln
  auf (z. B. "(Official Video)"), portiert aus dem bestehenden
  `download.py`.
