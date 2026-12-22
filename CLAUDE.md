# CLAUDE.md — ymt3 (YouTube → MP3)

## Projekt-Übersicht

Kleines CLI-Tool, das YouTube-Audio als MP3 (320 kbit/s) herunterlädt.
Kern ist [download.py](download.py) auf Basis von `yt-dlp` + FFmpeg.

Der Dateiname wird aus dem Videotitel gebildet und um typische Zusätze
bereinigt (`(Official Video)`, `[Audio]`, Jahreszahlen, `@handle` usw.) —
siehe `_NOISE`-Regex in [download.py](download.py).

## Bedienung

```bash
python download.py <url1> <url2> ...        # eine oder mehrere URLs
python download.py --file urls.txt          # URLs aus Datei (eine pro Zeile, # = Kommentar)
python download.py <url> --output <ordner>  # Zielordner (Default: downloads/)
```

Ausgabe landet in `downloads/`. Bereits vorhandene Dateien (gleicher Name)
werden übersprungen.

## Voraussetzungen

- `pip install -r requirements.txt` (yt-dlp)
- FFmpeg muss im PATH sein (für die MP3-Konvertierung)

## Konventionen

- Kein Framework, reines Standard-Python
- `downloads/` und `transcripts/` sind Ausgabe-Ordner → nicht committen (in `.gitignore`)
- Antworten auf Deutsch, kurz und direkt

## Bekannte Stolpersteine

- Fehlt FFmpeg, lädt yt-dlp zwar herunter, die MP3-Konvertierung schlägt aber fehl.
- `ignoreerrors=True` ist gesetzt: bei mehreren URLs laufen die übrigen weiter,
  auch wenn eine fehlschlägt — Ausgabe im Terminal prüfen.
