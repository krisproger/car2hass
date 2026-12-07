from pathlib import Path

ROOT = Path(__file__).parent.parent / "custom_components" / "cartelemetry"


def test_ingest_stores_bearing_timestamp_and_preserves_it_on_delta():
    src = (ROOT / "__init__.py").read_text(encoding="utf-8")
    assert '"bearing_timestamp": bearing_ts' in src
    assert 'samples = (routed.get("signal_index") or {}).get("location_bearing")' in src
    assert 'if bearing_ts is None and any_delta:' in src


def test_bearing_view_registered_without_auth():
    src = (ROOT / "__init__.py").read_text(encoding="utf-8")
    assert "class VehicleBearingView(HomeAssistantView):" in src
    assert 'url = "/api/cartelemetry/bearing/{entry_id}.svg"' in src
    assert "requires_auth = False" in src
    assert "hass.http.register_view(VehicleBearingView)" in src
    assert "render_bearing_svg(" in src


def test_tracker_publishes_rotation_and_dynamic_picture():
    src = (ROOT / "device_tracker.py").read_text(encoding="utf-8")
    assert 'f"/api/cartelemetry/bearing/{self._entry_id}.svg?v={self._rotation}"' in src
    assert '"/local/community/cartelemetry-card/car-top-new.svg"' in src
    assert 'attrs["rotation"] = self._rotation' in src
    assert "async_track_time_interval" in src
    assert 'async_track_time_interval(' in src
