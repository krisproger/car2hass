"""Voyah charging enum labels must reach both the app translator and HA."""

import ast
import re
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parent.parent
SIGNALS = ROOT / "signals.yaml"
CONST = ROOT / "custom_components" / "cartelemetry" / "const.py"
TRANSLATOR = ROOT / "Car2Hass" / "app" / "src" / "main" / "java" / "com" / "car2hass" / "SignalTranslator.java"


def _signals():
    return {s["key"]: s for s in yaml.safe_load(SIGNALS.read_text(encoding="utf-8"))["signals"]}


def test_voyah_charge_state_labels_are_confirmed_firmware_enums():
    signals = _signals()
    expected = {0: "off", 1: "init", 2: "standby", 3: "charging", 4: "end",
                5: "recovery fault", 6: "fault"}
    for key in ("ac_charge_state", "dc_charge_state"):
        labels = {int(k): v for k, v in signals[key]["labels"].items()}
        assert labels == expected, f"{key}: {labels}"


def test_voyah_charge_connector_and_wireless_labels():
    signals = _signals()
    for key in ("ac_charge_connected", "dc_charge_connected"):
        assert signals[key]["labels"] == {0: "disconnected", 1: "connected"}
    wireless = {int(k): v for k, v in signals["wireless_charge_state"]["labels"].items()}
    assert wireless == {0: "no charge", 1: "charging", 2: "finished", 3: "fault", 4: "disconnected"}


def test_charging_state_truthy_covers_voyah_active_states():
    signals = _signals()
    truthy = {v.lower() for v in signals["charging_state"]["truthy"]}
    assert {"charging", "timer charging", "immediately charging"} <= truthy


def test_generated_const_and_java_labels_match():
    signals = _signals()
    for key in ("ac_charge_state", "dc_charge_state", "plug_connect_state",
                "discharge_connect_state", "obc_discharge_switch", "wireless_charge_state"):
        expected = {str(k): v for k, v in signals[key]["labels"].items()}
        assert expected, f"{key} labels must be generated"

    const_text = CONST.read_text(encoding="utf-8")
    m = re.search(r"ENUM_LABELS\s*=\s*(\{.*?\n\})", const_text, re.S)
    assert m, "ENUM_LABELS literal not found in const.py"
    enum_labels = ast.literal_eval(m.group(1))
    assert enum_labels["ac_charge_state"]["0"] == "off"
    assert enum_labels["dc_charge_state"]["3"] == "charging"
    assert enum_labels["obc_discharge_switch"]["2"] == "on"

    java = TRANSLATOR.read_text(encoding="utf-8")
    assert 'ENUM_LABELS.put("ac_charge_state", "0:off,1:init,2:standby,3:charging,4:end,5:recovery fault,6:fault");' in java
    assert 'ENUM_LABELS.put("obc_discharge_switch", "0:not requested,1:off,2:on");' in java
