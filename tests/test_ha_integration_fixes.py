"""Static regression checks for the Home Assistant integration fixes (2026-12-16)."""

import ast
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
INTEGRATION = ROOT / "custom_components" / "cartelemetry"


def test_climate_uses_native_temperature_api():
    import re
    source = (INTEGRATION / "climate.py").read_text(encoding="utf-8")
    assert "_attr_native_temperature_unit" in source
    assert "_attr_native_current_temperature" in source
    assert "_attr_native_target_temperature" in source
    assert not re.search(r"_attr_temperature_unit\b", source)
    assert not re.search(r"_attr_current_temperature\b", source)
    assert not re.search(r"_attr_target_temperature\b", source)


def test_bearing_view_reads_asset_off_event_loop():
    source = (INTEGRATION / "__init__.py").read_text(encoding="utf-8")
    tree = ast.parse(source)
    get_node = None
    for node in ast.walk(tree):
        if isinstance(node, ast.ClassDef) and node.name == "VehicleBearingView":
            for child in node.body:
                if isinstance(child, (ast.FunctionDef, ast.AsyncFunctionDef)) \
                        and child.name == "get":
                    get_node = child
    assert get_node is not None
    calls = []
    for node in ast.walk(get_node):
        if isinstance(node, ast.Call):
            func = node.func
            if isinstance(func, ast.Attribute):
                calls.append(func.attr)
            elif isinstance(func, ast.Name):
                calls.append(func.id)
    assert "read_text" not in calls
    assert "open" not in calls
    assert "async_add_executor_job" in calls
