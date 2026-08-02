# YT zu MP3 als Termux-"App"

Wandelt einen YouTube-Link aus der Zwischenablage in eine MP3-Datei um.
Der Zielordner wird per Dropdown ausgewaehlt. Laeuft komplett lokal auf
dem Android-Handy ueber Termux, per Home-Bildschirm-Icon (Termux:Widget)
startbar wie eine App.

## Einmalige Einrichtung

1. **Termux** und **Termux:API** installieren (beide aus F-Droid, nicht aus
   dem Play Store – die Play-Store-Versionen sind veraltet und
   funktionieren nicht zusammen mit F-Droid-Termux).
2. **Termux:Widget** installieren (ebenfalls F-Droid) – erzeugt das
   Home-Bildschirm-Icon.
3. In Termux ausfuehren:

   ```sh
   pkg update
   pkg install python ffmpeg termux-api git
   termux-setup-storage   # Zugriff auf den normalen Speicher erlauben
   ```

4. Dieses Repo nach `~/ymp3` klonen (falls noch nicht vorhanden) und
   Python-Abhaengigkeiten installieren:

   ```sh
   git clone <repo-url> ~/ymp3
   pip install -r ~/ymp3/requirements.txt
   chmod +x ~/ymp3/termux/run.sh
   ```

5. Mindestens einen Zielordner anlegen (erscheint dann im Dropdown), z.B.:

   ```sh
   mkdir -p ~/storage/shared/Music/YT-MP3/Musik
   mkdir -p ~/storage/shared/Music/YT-MP3/Podcasts
   ```

   Weitere Ordner koennen jederzeit dazukommen (auch per Dateimanager) –
   sie tauchen beim naechsten Start automatisch im Dropdown auf.

6. Home-Bildschirm-Icon einrichten:

   ```sh
   mkdir -p ~/.shortcuts
   ln -s ~/ymp3/termux/run.sh ~/.shortcuts/"YT zu MP3.sh"
   ```

   Dann auf dem Homescreen ein Termux:Widget hinzufuegen und "YT zu MP3"
   als Shortcut auswaehlen.

## Benutzung

1. YouTube-Link in der YouTube-App oder im Browser kopieren.
2. Auf das "YT zu MP3"-Icon auf dem Homescreen tippen.
3. Zielordner im Dropdown auswaehlen.
4. Fertig – Fortschritt läuft im sich öffnenden Terminal, eine
   Benachrichtigung meldet, wenn die MP3-Datei gespeichert wurde.

Die Dateien landen unter `~/storage/shared/Music/YT-MP3/<Ordner>/` und
sind damit ganz normal ueber jede Dateimanager- oder Musik-App
erreichbar.

## Anpassungen

- Anderer Basisordner: Umgebungsvariable `YMP3_BASE_DIR` setzen, z.B. in
  `~/.bashrc`:

  ```sh
  export YMP3_BASE_DIR="$HOME/storage/shared/Download/YT-MP3"
  ```

- Falls sich das JSON-Format von `termux-dialog` in einer neueren
  Termux:API-Version aendert, betrifft das nur die `json_get`-Hilfsfunktion
  in `run.sh`.
