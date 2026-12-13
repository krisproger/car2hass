from pathlib import Path

import card_assets

ROOT = Path(__file__).parent.parent
CARD = ROOT / "custom_components" / "cartelemetry" / "www" / "history-card.js"
MODEL = ROOT / "custom_components" / "cartelemetry" / "www" / "history-model.js"
INIT = (ROOT / "custom_components" / "cartelemetry" / "__init__.py").read_text(encoding="utf-8")
DOC = ROOT / "mkdocs" / "docs" / "integration" / "history-card.md"


def test_history_card_resource_is_known():
    assert "history-card.js" in card_assets.CARD_FILES
    base = "/local/community/cartelemetry-card"
    assert card_assets.target_url(
        f"{base}/history-card.js?v=3.7.0-beta.3", base, "3.8.0-beta.1"
    ) == f"{base}/history-card.js?v=3.8.0-beta.1"


def test_history_card_is_registered_and_safe():
    assert CARD.is_file()
    assert MODEL.is_file()
    card = CARD.read_text(encoding="utf-8")
    assert 'customElements.get("cartelemetry-history-card")' in card
    assert 'type: "cartelemetry-history-card"' in card
    assert "callService" not in card
    assert "history-card.js" in INIT
    assert "byd-song-pro.svg" in INIT



def test_history_card_docs_example():
    doc = (ROOT / "mkdocs" / "docs" / "integration" / "history-card.md")
    assert doc.is_file()
    text = doc.read_text(encoding="utf-8")
    assert "custom:cartelemetry-history-card" in text
    assert "device_tracker.bydsongpro_location_2" in text
    assert "Нет данных" in text
    assert "brake_pedal" in text
    assert "engine_rpm" in text
    assert "внешние тайлы" in text.lower() or "внешних тайлов" in text.lower()
