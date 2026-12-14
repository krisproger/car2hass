"""Headless-Chrome checks for the Android vehicle WebView shell."""

import html
import json
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

import pytest

ROOT = Path(__file__).parent.parent
ASSETS = ROOT / "Car2Hass" / "app" / "src" / "main" / "assets" / "vehicle"
SHELL = ASSETS / "index.html"
SVG = ASSETS / "byd-song-pro-native.svg"

pytestmark = pytest.mark.skipif(
    shutil.which("google-chrome") is None,
    reason="google-chrome not installed",
)

DRIVER = """<script>
window.CarBridge = {taps: [], onPartTap: function (p) { this.taps.push(p); }};
var state = {
  doors: {fl: "open", fr: "closed", rl: "unknown", rr: "closed"},
  windows: {fl: "open", fr: "closed", rl: "unknown", rr: "closed"},
  headlights: "on", sidelights: "off", brake: "unknown",
  turnLeft: "on", turnRight: "on", engineRunning: "on", stale: true,
  unknownParts: ["brake"], staleParts: ["window-rl"]
};
window.setCarState(state);
var svg = document.querySelector("#carBox svg");
var attrs = {};
["door-fl", "window-fl", "headlights", "tail-lights", "brake-lights",
 "turn-left", "turn-right", "engine-running", "stale"].forEach(function (k) {
  attrs[k] = svg.getAttribute("data-" + k);
});
var motion = {};
function motionState(speed, stale) {
  var copy = JSON.parse(JSON.stringify(state));
  copy.speed = speed; copy.stale = stale;
  window.setCarState(copy);
  var lines = svg.querySelector(".motion-lines");
  return {
    moving: svg.getAttribute("data-moving"),
    duration: parseFloat(svg.style.getPropertyValue("--byd-motion-duration")),
    display: lines ? getComputedStyle(lines).display : null
  };
}
motion.moving = motionState(52, false);
motion.zero = motionState(0, false);
motion.stale = motionState(null, true);
window.setCarState(state);
var cycle = svg.querySelector(".signal-cycle");
var anim = cycle.getAnimations()[0];
window.setCarState(state);
var svg2 = document.querySelector("#carBox svg");
var cycle2 = svg2.querySelector(".signal-cycle");
var anim2 = cycle2.getAnimations()[0];
var badges = Array.prototype.map.call(
  document.querySelectorAll(".part-badge"), function (e) { return e.textContent; });
document.querySelector('[data-part="door-fl"]').dispatchEvent(
  new MouseEvent("click", {bubbles: true}));
var stage = document.getElementById("stage");
var box = document.getElementById("carBox");
stage.style.width = "320px"; stage.style.height = "640px"; layout();
var portraitSquare = box.clientWidth === box.clientHeight && box.clientWidth === 320;
stage.style.width = "640px"; stage.style.height = "320px"; layout();
var landscapeSquare = box.clientWidth === box.clientHeight && box.clientWidth === 320;
document.getElementById("result").textContent = JSON.stringify({
  attrs: attrs, same_svg: svg === svg2,
  same_animation: anim !== undefined && anim === anim2,
  motion: motion, badges: badges, taps: window.CarBridge.taps,
  portrait_square: portraitSquare, landscape_square: landscapeSquare
});
</script>"""


def test_vehicle_webview_shell():
    page = SHELL.read_text(encoding="utf-8").replace(
        "<!--SVG-->", SVG.read_text(encoding="utf-8")
    )
    page = page.replace("</body>", '<pre id="result"></pre>' + DRIVER + "</body>")
    with tempfile.TemporaryDirectory(prefix="vehicle-webview-") as tmp:
        path = Path(tmp) / "vehicle.html"
        path.write_text(page, encoding="utf-8")
        out = subprocess.run(
            [
                "google-chrome", "--headless=new", "--disable-gpu", "--no-sandbox",
                "--allow-file-access-from-files", "--virtual-time-budget=3000",
                "--dump-dom", path.as_uri(),
            ],
            capture_output=True, text=True, timeout=60,
        )
    assert out.returncode == 0, out.stderr
    match = re.search(r'<pre id="result">(.*?)</pre>', out.stdout, re.S)
    assert match is not None, out.stdout[-2000:]
    data = json.loads(html.unescape(match.group(1)))

    attrs = data["attrs"]
    assert attrs["door-fl"] == "open"
    assert attrs["window-fl"] == "open"
    assert attrs["headlights"] == "on"
    assert attrs["tail-lights"] == "off"
    assert attrs["brake-lights"] == "off"
    assert attrs["turn-left"] == "on"
    assert attrs["turn-right"] == "on"
    assert attrs["engine-running"] == "on"
    assert attrs["stale"] == "true"

    assert data["motion"]["moving"]["moving"] == "on"
    assert data["motion"]["moving"]["display"] == "inline"
    assert 0.25 <= data["motion"]["moving"]["duration"] <= 1.0
    assert data["motion"]["zero"]["moving"] == "off"
    assert data["motion"]["zero"]["display"] == "none"
    assert data["motion"]["stale"]["moving"] == "off"
    assert data["same_svg"] is True
    assert data["same_animation"] is True
    assert data["badges"] == ["?", "!"]
    assert data["taps"] == ["door-fl"]
    assert data["portrait_square"] is True
    assert data["landscape_square"] is True
