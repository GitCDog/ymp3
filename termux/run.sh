#!/data/data/com.termux/files/usr/bin/bash
# YouTube -> MP3 fuer Termux: Link kommt aus der Zwischenablage,
# Zielordner wird per Dropdown (Termux:API) ausgewaehlt.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_DIR="$(dirname "$SCRIPT_DIR")"
BASE_DIR="${YMP3_BASE_DIR:-$HOME/storage/shared/Music/YT-MP3}"

json_get() {
    # json_get <field> liest ein Feld aus JSON auf stdin
    python3 -c "import json,sys; print(json.load(sys.stdin).get('$1',''))" 2>/dev/null || true
}

if ! command -v termux-clipboard-get >/dev/null 2>&1; then
    echo "Termux:API fehlt. Bitte die Termux:API App installieren und 'pkg install termux-api' ausfuehren."
    exit 1
fi

mkdir -p "$BASE_DIR"

# 1. Link aus der Zwischenablage holen
URL="$(termux-clipboard-get || true)"
case "$URL" in
    *youtube.com/*|*youtu.be/*) ;;
    *)
        termux-toast "Kein YouTube-Link in der Zwischenablage"
        exit 1
        ;;
esac

# 2. Vorhandene Unterordner einsammeln, notfalls einen Standardordner anlegen
DIRS=()
for d in "$BASE_DIR"/*/; do
    [ -d "$d" ] && DIRS+=("$(basename "$d")")
done
if [ "${#DIRS[@]}" -eq 0 ]; then
    mkdir -p "$BASE_DIR/Musik"
    DIRS=("Musik")
fi
DIRS_CSV="$(IFS=,; echo "${DIRS[*]}")"

# 3. Zielordner per Dropdown auswaehlen lassen
RESULT="$(termux-dialog spinner -t "Zielordner waehlen" -v "$DIRS_CSV")"
CODE="$(echo "$RESULT" | json_get code)"
DIRNAME="$(echo "$RESULT" | json_get text)"

if [ "$CODE" != "0" ] || [ -z "$DIRNAME" ]; then
    termux-toast "Abgebrochen"
    exit 0
fi

TARGET="$BASE_DIR/$DIRNAME"

# 4. Download starten
termux-notification --id ymp3 --title "YT zu MP3" --content "Lade herunter nach $DIRNAME ..." --ongoing

if python3 "$REPO_DIR/download.py" "$URL" -o "$TARGET"; then
    termux-notification --id ymp3 --title "YT zu MP3" --content "Fertig! Gespeichert in $DIRNAME"
    termux-toast "Fertig! Gespeichert in $DIRNAME"
else
    termux-notification --id ymp3 --title "YT zu MP3" --content "Fehler beim Download"
    termux-toast "Fehler beim Download"
    exit 1
fi
