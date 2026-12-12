from pathlib import Path

import card_assets

ROOT = Path(__file__).parent.parent
INIT = (ROOT / "custom_components/cartelemetry/__init__.py").read_text(encoding="utf-8")
TRACKER = (ROOT / "custom_components/cartelemetry/device_tracker.py").read_text(encoding="utf-8")
CAR = (ROOT / "custom_components/cartelemetry/www/car-card.js").read_text(encoding="utf-8")
VEH = (ROOT / "custom_components/cartelemetry/www/vehicle-card.js").read_text(encoding="utf-8")
TS = (ROOT / "info/card/www/car-card.ts").read_text(encoding="utf-8")


def test_resources_are_versioned_and_updated():
    assert "?v={INTEGRATION_VERSION}" in INIT
    assert "async_update_item" in INIT
    assert "async_delete_item" in INIT
    assert "target_url(" in INIT
    assert "item_id" in INIT


def test_resource_urls_are_normalized():
    base = "/local/community/cartelemetry-card"
    version = "3.7.0-beta.3"
    expected = f"{base}/car-card.js?v={version}"
    assert card_assets.target_url(f"{base}/car-card.js", base, version) == expected
    assert card_assets.target_url(f"{base}/car-card.js?v=3.7.0-beta.2", base, version) == expected
    assert card_assets.target_url("/cartelemetry/car-card.js", base, version) == expected
    assert card_assets.target_url("/other/car-card.js", base, version) is None


def test_picture_and_svg_are_cache_busted():
    assert "&ver={INTEGRATION_VERSION}" in TRACKER
    assert "ETag" in INIT
    assert "no-cache" in INIT


def test_both_modules_define_idempotently():
    assert 'customElements.get("cartelemetry-car-card")' in CAR
    assert 'customElements.get("cartelemetry-vehicle-card")' in VEH
    assert 'customElements.get("cartelemetry-vehicle-card-editor")' in VEH
    assert "window.customCards.some" in CAR
    assert "window.customCards.some" in VEH
    assert "@customElement" not in TS


def test_card_fallback_is_versioned():
    assert "CARD_VERSION" in CAR
    assert "?v=${CARD_VERSION}" in CAR
