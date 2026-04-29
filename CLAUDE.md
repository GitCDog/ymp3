# ymp3

Downloads songs as MP3 from YouTube using yt-dlp.

## Setup
- Python + yt-dlp + ffmpeg required
- Install: `pip install yt-dlp` and `brew install ffmpeg` (mac) / `apt install ffmpeg` (linux)

## How to download songs
When the user shares a screenshot or list of songs, run `download.py` with `ytsearch1:` queries:

```bash
python download.py \
  "ytsearch1:Artist Song Title" \
  "ytsearch1:Artist2 Song Title2" \
  -o downloads
```

MP3s are saved to the `downloads/` folder at 320kbps.

## Notes
- Use `ytsearch1:` prefix to search YouTube by name (no URLs needed)
- The script auto-cleans noisy titles (removes "Official Video", year tags, etc.)
- Run with `--no-check-certificates` if SSL errors occur on the network
