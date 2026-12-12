import shutil
import subprocess
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).parent.parent


@pytest.mark.skipif(
    shutil.which("google-chrome") is None,
    reason="google-chrome not installed",
)
def test_byd_canvas_has_margin_at_all_rotations():
    out = subprocess.run(
        [sys.executable, str(ROOT / "scripts" / "check_byd_svg_canvas.py")],
        capture_output=True, text=True, timeout=120,
    )
    assert out.returncode == 0, out.stdout + out.stderr
    assert "OK" in out.stdout
