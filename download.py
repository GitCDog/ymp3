import argparse
import re
import sys
from pathlib import Path

import yt_dlp

# Common YouTube title noise to strip
_NOISE = re.compile(
    r"\s*[\(\[]"
    r"(?:official\s*(?:music\s*)?(?:video|audio|clip|lyric(?:s)?(?:\s*video)?)|"
    r"audio|lyric(?:s)?(?:\s*video)?|mv|hd|4k|"
    r"премьера\s*(?:трека|клипа)|"
    r"(?:19|20)\d{2}"
    r")[^\)\]]*[\)\]]"
    r"|\s*@\S+"
    r"|\s*\|\s*(?:19|20)\d{2}",
    re.IGNORECASE,
)


def _clean_title(title: str) -> str:
    return _NOISE.sub("", title).strip(" -–—,.")


def _rename_hook(info: dict) -> None:
    if info.get("status") != "finished":
        return
    filename = info.get("filename") or info.get("filepath")
    if not filename:
        return
    path = Path(filename).with_suffix(".mp3")
    if not path.exists():
        return
    raw_title = info.get("title", path.stem)
    clean = _clean_title(raw_title)
    target = path.with_name(clean + ".mp3")
    if path != target and not target.exists():
        path.rename(target)
        print(f"Saved: {target.name}")


def download_mp3(urls: list[str], output_dir: str = "downloads") -> None:
    out = Path(output_dir)
    out.mkdir(parents=True, exist_ok=True)

    ydl_opts = {
        "format": "bestaudio/best",
        "outtmpl": str(out / "%(title)s.%(ext)s"),
        "postprocessors": [
            {
                "key": "FFmpegExtractAudio",
                "preferredcodec": "mp3",
                "preferredquality": "320",
            }
        ],
        "postprocessor_hooks": [_rename_hook],
        "noplaylist": True,
        "quiet": False,
        "ignoreerrors": True,
    }

    with yt_dlp.YoutubeDL(ydl_opts) as ydl:
        ydl.download(urls)


def main() -> None:
    parser = argparse.ArgumentParser(description="Download YouTube audio as MP3")
    parser.add_argument("urls", nargs="*", help="One or more YouTube URLs")
    parser.add_argument("--file", "-f", help="Text file with one URL per line")
    parser.add_argument(
        "--output", "-o", default="downloads", help="Output directory (default: downloads)"
    )
    args = parser.parse_args()

    urls = list(args.urls)

    if args.file:
        with open(args.file) as f:
            urls += [line.strip() for line in f if line.strip() and not line.startswith("#")]

    if not urls:
        parser.print_help()
        sys.exit(1)

    download_mp3(urls, args.output)


if __name__ == "__main__":
    main()
