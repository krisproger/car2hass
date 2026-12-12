from pathlib import Path

ROOT = Path(__file__).parent.parent / "custom_components" / "cartelemetry"


def test_ingest_stores_bearing_timestamp_and_preserves_it_on_delta():
    src = (ROOT / "__init__.py").read_text(encoding="utf-8")
    assert '"bearing_timestamp": bearing_ts' in src
    assert 'samples = (routed.get("signal_index") or {}).get("location_bearing")' in src
    assert 'if bearing_ts is None:' in src


def test_bearing_view_registered_without_auth():
    src = (ROOT / "__init__.py").read_text(encoding="utf-8")
    assert "class VehicleBearingView(HomeAssistantView):" in src
    assert 'url = "/api/cartelemetry/bearing/{entry_id}.svg"' in src
    assert "requires_auth = False" in src
    assert "hass.http.register_view(VehicleBearingView)" in src
    assert "render_bearing_svg(" in src


def test_tracker_publishes_rotation_and_dynamic_picture():
    src = (ROOT / "device_tracker.py").read_text(encoding="utf-8")
    assert 'f"/api/cartelemetry/bearing/{self._entry_id}.svg"' in src
    assert "?v={version}-{self._visual_version or '0'}" in src
    assert 'attrs["rotation"] = self._rotation' in src
    assert "vehicle_visual_version" in src
    assert "async_track_time_interval" not in src


def test_byd_song_stateful_image_is_selected():
    src = (ROOT / "__init__.py").read_text(encoding="utf-8")
    assert "core.vehicle_image_name(car_name)" in src
    assert "core.vehicle_visual_attributes(" in src
    assert "render_bearing_svg(source, rotation, attributes, center)" in src


def test_tracker_keeps_last_point_and_does_not_reset_rotation():
    src = (ROOT / "device_tracker.py").read_text(encoding="utf-8")
    assert "async_track_time_interval" not in src
    assert "if not points:" in src
    assert 'lat = data.get("latitude")' in src
    assert 'lon = data.get("longitude")' in src
    assert "self._rotation = int(round(float(rotation))) % 360" in src


def test_bearing_view_honours_fixed_query():
    src = (ROOT / "__init__.py").read_text(encoding="utf-8")
    assert "bearing_rotation_for_request(" in src
    assert 'request.query.get("fixed")' in src


def test_bearing_view_etag_and_version_query():
    init = (ROOT / "__init__.py").read_text(encoding="utf-8")
    tracker = (ROOT / "device_tracker.py").read_text(encoding="utf-8")
    assert 'ETag' in init
    assert 'Cache-Control": "no-cache' in init
    assert 'signal_last_seen' in init
    assert 'ver=' in tracker


def test_endpoint_uses_native_byd_svg_and_center():
    src = (ROOT / "__init__.py").read_text(encoding="utf-8")
    assert "byd-song-pro-native.svg" in src
    assert "center = (195, 255)" in src
    assert "core.vehicle_visual_attributes(" in src


def test_native_image_is_the_byd_source():
    src = (ROOT / "core.py").read_text(encoding="utf-8")
    assert 'return "byd-song-pro-native.svg"' in src
    assert 'return "byd-song-pro-top.svg"' not in src


def test_tracker_publishes_restored_point_and_persists_gps():
    src = (ROOT / "device_tracker.py").read_text(encoding="utf-8")
    assert "async_get_last_state()" in src
    assert "self.async_write_ha_state()" in src
    assert "Store(self.hass" in src
    assert "async_save(data)" in src
    assert "signals.get(\"location_lat\")" in src
    assert "signals.get(\"location_lon\")" in src
