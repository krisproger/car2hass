from pathlib import Path

ROOT = Path(__file__).parent.parent
LAYOUT = (ROOT / "Car2Hass/app/src/main/res/layout/activity_main.xml").read_text(encoding="utf-8")
VEHICLE = (ROOT / "Car2Hass/app/src/main/res/layout/vehicle_view.xml").read_text(encoding="utf-8")
MAIN = (ROOT / "Car2Hass/app/src/main/java/com/car2hass/MainActivity.java").read_text(encoding="utf-8")
CTRL = (ROOT / "Car2Hass/app/src/main/java/com/car2hass/VehicleTabController.java").read_text(encoding="utf-8")
RU = (ROOT / "Car2Hass/app/src/main/res/values-ru/strings.xml").read_text(encoding="utf-8")


def test_vehicle_tab_is_in_navigation():
    assert 'android:id="@+id/navVehicle"' in LAYOUT
    assert 'android:id="@+id/vehicleView"' in LAYOUT
    assert 'android:text="@string/nav_vehicle"' in LAYOUT
    assert "VEHICLE_INDEX = 1" in MAIN
    assert "SETTINGS_INDEX = 4" in MAIN
    assert "navVehicle.setOnClickListener" in MAIN
    assert "vehicleTab.onTabSelected()" in MAIN


def test_vehicle_layout_ids():
    for name in ("vehicleRoot", "vehicleWebView", "vehiclePanel", "vehicleDetails",
                 "vehicleStale", "vehicleDemoSwitch", "vehicleDemoBanner",
                 "vehicleDemoPanel"):
        assert f'@+id/{name}' in VEHICLE


def test_orientation_only_on_vehicle_tab():
    assert "SCREEN_ORIENTATION_FULL_SENSOR" in MAIN
    assert "SCREEN_ORIENTATION_LANDSCAPE" in MAIN
    assert "vehicleTab.applyOrientation()" in MAIN
    assert "onConfigurationChanged" in MAIN


def test_vehicle_strings_are_localized():
    assert '<string name="nav_vehicle">Автомобиль</string>' in RU
    assert '<string name="vehicle_no_data">Нет данных</string>' in RU
    assert '<string name="vehicle_demo">Деморежим</string>' in RU


def test_controller_lifecycle_stub():
    for method in ("setup", "onTabSelected", "onTabHidden", "applyOrientation",
                   "render", "onPause", "onResume", "destroy"):
        assert f"public void {method}(" in CTRL


def test_demo_mode_is_native_and_local():
    assert "vehicleDemoSwitch" in CTRL
    assert "setOnCheckedChangeListener" in CTRL
    assert "vehicleDemoPanel" in CTRL
    assert "VehicleTabState.demoSnapshot" in CTRL
    assert "engine" in CTRL
    assert "CommandExecutor" not in CTRL
    assert "callService" not in CTRL


def test_webview_is_local_and_safe():
    assert "setJavaScriptEnabled(true)" in CTRL
    assert "setAllowFileAccess(true)" in CTRL
    assert "setAllowFileAccessFromFileURLs(false)" in CTRL
    assert "addJavascriptInterface" in CTRL
    assert 'loadDataWithBaseURL(' in CTRL
    assert "file:///android_asset/vehicle/" in CTRL
    assert "evaluateJavascript" in CTRL
    assert "VehicleTabState" in CTRL
    assert "setRequestedOrientation" not in CTRL
    assert "CommandExecutor" not in CTRL
    assert "callService" not in CTRL
