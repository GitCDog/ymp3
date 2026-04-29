import argparse
import sys
from pathlib import Path

import yt_dlp


def download_mp3(urls: list[str], output_dir: str = "downloads") -> None:
    out = Path(output_dir)
    out.mkdir(parents=True, exist_ok=True)

    ydl_opts = {
        "format": "bestaudio/best",
        "outtmpl": str(out / "%(artist,uploader)s - %(title)s.%(ext)s"),
        "postprocessors": [
            {
                "key": "FFmpegExtractAudio",
                "preferredcodec": "mp3",
                "preferredquality": "320",
            }
        ],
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
