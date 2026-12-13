#!/usr/bin/env python3
"""Render the BYD badge at five rotations and check it never touches the edge."""

import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image, ImageChops

ROOT = Path(__file__).resolve().parent.parent
INTEGRATION = ROOT / "custom_components" / "cartelemetry"
SVG = Path(sys.argv[1]) if len(sys.argv) > 1 else (
    INTEGRATION / "www" / "byd-song-pro-native.svg"
)
ANGLES = (0, 45, 90, 180, 270)
SIZE = 600
EDGE = 4


def render(angle: int, out_dir: Path) -> Path:
    sys.path.insert(0, str(INTEGRATION))
    from bearing_image import render_bearing_svg

    worst_case = {
        "door-fl": "open", "door-fr": "open",
        "door-rl": "open", "door-rr": "open",
        "window-fl": "open", "window-fr": "open",
        "window-rl": "open", "window-rr": "open",
        "headlights": "on", "tail-lights": "on", "brake-lights": "on",
        "turn-left": "on", "turn-right": "on",
    }
    svg = render_bearing_svg(
        SVG.read_text(encoding="utf-8"), angle, worst_case, (195, 255)
    )
    svg_path = out_dir / f"byd-{angle}.svg"
    svg_path.write_text(svg, encoding="utf-8")

    html_path = out_dir / f"byd-{angle}.html"
    html_path.write_text(
        "<!doctype html><meta charset=utf-8>"
        "<style>html,body{margin:0;background:#fff}img{width:600px;height:600px;display:block}</style>"
        f'<img src="{svg_path.as_uri()}">',
        encoding="utf-8",
    )
    png_path = out_dir / f"byd-{angle}.png"
    result = subprocess.run(
        [
            "google-chrome", "--headless=new", "--disable-gpu", "--no-sandbox",
            "--hide-scrollbars", "--force-device-scale-factor=1",
            f"--window-size={SIZE},{SIZE}", f"--screenshot={png_path}",
            html_path.as_uri(),
        ],
        capture_output=True, text=True, timeout=60,
    )
    if result.returncode != 0:
        raise SystemExit(result.stderr or "chrome failed")
    return png_path


def content_mask(png_path: Path):
    image = Image.open(png_path).convert("RGB")
    white = Image.new("RGB", image.size, (255, 255, 255))
    diff = ImageChops.difference(image, white).convert("L")
    return image, diff


def content_bbox(png_path: Path):
    _, diff = content_mask(png_path)
    return diff.getbbox()


def content_radius(png_path: Path) -> float:
    _, diff = content_mask(png_path)
    width, height = diff.size
    cx, cy = width / 2, height / 2
    box = diff.getbbox()
    if box is None:
        return 0.0
    left, top, right, bottom = box
    pixels = diff.load()
    max_r = 0.0
    for y in range(top, bottom):
        for x in range(left, right):
            if pixels[x, y] > 8:
                r = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
                if r > max_r:
                    max_r = r
    return max_r


def main() -> int:
    with tempfile.TemporaryDirectory(prefix="byd-canvas-") as tmp:
        for angle in ANGLES:
            png = render(angle, Path(tmp))
            bbox = content_bbox(png)
            if bbox is None:
                raise SystemExit(f"FAIL {angle}°: empty render")
            radius = content_radius(png)
            left, top, right, bottom = bbox
            print(f"{angle:>3}°: bbox={bbox} radius={radius:.1f}")
            if left < EDGE or top < EDGE or right > SIZE - EDGE or bottom > SIZE - EDGE:
                raise SystemExit(f"FAIL {angle}°: content touches the canvas edge")
            if radius > SIZE / 2 - 10:
                raise SystemExit(f"FAIL {angle}°: content leaves the rounded-badge circle")
    print("OK: no clipping at 0/45/90/180/270")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
