from pathlib import Path

ROOT = Path(__file__).parent.parent / "custom_components" / "cartelemetry"


def test_tracker_initializes_extra_attributes_before_restore():
    """Restoring fix_time must not read an uninitialized Entity attribute."""
    src = (ROOT / "device_tracker.py").read_text(encoding="utf-8")
    assert "self._attr_extra_state_attributes = {}" in src
    assert 'getattr(self, "_attr_extra_state_attributes", None)' in src
    assert 'extra["fix_time"] = self._last_fix_time' in src
