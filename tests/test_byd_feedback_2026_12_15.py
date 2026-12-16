"""Regression checks for the BYD owner feedback received on 2026-12-15.

The smart-home settings card must not show two identical "Configure servers"
buttons, and the update progress must open the settings tab (not Rules).
"""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SMARTHOME = ROOT / "Car2Hass/app/src/main/res/layout/settings_section_smarthome.xml"
MAIN = ROOT / "Car2Hass/app/src/main/java/com/car2hass/MainActivity.java"


def test_smarthome_has_one_configure_servers_button():
    xml = SMARTHOME.read_text(encoding="utf-8")
    assert xml.count("@string/settings_configure_servers") == 1
    assert 'android:id="@+id/btnTest"' not in xml


def test_update_progress_opens_settings_tab():
    source = MAIN.read_text(encoding="utf-8")
    start = source.index("private void showUpdateSection()")
    end = source.index("private void selectTab(int index)", start)
    body = source[start:end]
    assert "selectTab(SETTINGS_INDEX);" in body
    assert "selectTab(3);" not in body
