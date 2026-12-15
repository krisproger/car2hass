# scripts/gen_registry.py
import re, json, os

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APP = os.path.join(REPO, "Car2Hass", "app", "src", "main")
ASSETS = os.path.join(APP, "assets")
JAVA = os.path.join(APP, "java", "com", "car2hass")

SENSOR_LABELS = {"en": {}, "ru": {}}


def _load_sensor_labels():
    for lang, folder in (("en", "values"), ("ru", "values-ru")):
        path = os.path.join(APP, "res", folder, "strings.xml")
        try:
            text = open(path, encoding="utf-8").read()
        except OSError:
            continue
        for key, value in re.findall(
                r'<string name="sensor_([a-z0-9_]+)">(.*?)</string>', text):
            SENSOR_LABELS[lang].setdefault(key, value)

_load_sensor_labels()

SIGNAL_CATEGORIES = {}


def _load_signal_categories():
    import importlib.util
    path = os.path.join(REPO, "scripts", "signal_categories.py")
    spec = importlib.util.spec_from_file_location("signal_categories", path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    try:
        import yaml
        signals = yaml.safe_load(
            open(os.path.join(REPO, "signals.yaml"), encoding="utf-8").read())["signals"]
        for s in signals:
            if s.get("key"):
                SIGNAL_CATEGORIES[s["key"]] = s.get("category") or mod.category_for(s["key"])
    except Exception:
        pass


_load_signal_categories()


GPS_SENSORS = [
    ("location_lat", "Latitude", "gps", None),
    ("location_lon", "Longitude", "gps", None),
    ("location_speed", "GPS speed", "gps", "km/h"),
    ("location_bearing", "Bearing / azimuth", "gps", "deg"),
    ("location_altitude", "Altitude", "gps", "m"),
    ("location_accuracy", "Location accuracy", "gps", "m"),
    ("location_provider", "Location provider", "gps", None),
]

# Android OS device sensors, emitted by the always-on system channel worker
# (SystemWorker). They are device-level, not GPS-related.
DEVICE_SENSORS = [
    ("device_battery", "Device battery level", "device", "%"),
    ("device_pressure", "Barometric pressure", "device", "hPa"),
    ("system_media_volume", "System media volume", "device", "%"),
]

# Phone sensor source (PhoneSensorSource): a curated Android phone sensor set
# exported as `phone_*` keys and routed to the phone device by the HA
# integration. App-supplied like the system channel; never probed over a car
# channel. Mirrors the `phone_*` entries in signals.yaml.
PHONE_SENSORS = [
    ("phone_battery_level", "Battery level", "num", "%"),
    ("phone_battery_state", "Battery state", "enum", None),
    ("phone_charger_type", "Charger type", "enum", None),
    ("phone_is_charging", "Is charging", "enum", None),
    ("phone_battery_health", "Battery health", "enum", None),
    ("phone_battery_temperature", "Battery temperature", "num", "°C"),
    ("phone_battery_power", "Battery power", "num", "W"),
    ("phone_remaining_charge_time", "Remaining charge time", "num", "s"),
    ("phone_connection_type", "Connection type", "enum", None),
    ("phone_wifi_ssid", "Wi-Fi SSID", "enum", None),
    ("phone_wifi_bssid", "Wi-Fi BSSID", "enum", None),
    ("phone_wifi_frequency", "Wi-Fi frequency", "num", "MHz"),
    ("phone_wifi_ip", "Wi-Fi IP", "enum", None),
    ("phone_wifi_link_speed", "Wi-Fi link speed", "num", "Mbit/s"),
    ("phone_wifi_signal", "Wi-Fi signal", "num", "dBm"),
    ("phone_wifi_state", "Wi-Fi state", "enum", None),
    ("phone_hotspot_state", "Hotspot state", "enum", None),
    ("phone_transport_type", "Transport type", "enum", None),
    ("phone_screen_brightness", "Screen brightness", "num", None),
    ("phone_screen_off_timeout", "Screen off timeout", "num", "ms"),
    ("phone_screen_orientation", "Screen orientation", "enum", None),
    ("phone_screen_rotation", "Screen rotation", "num", "deg"),
    ("phone_doze", "Doze mode", "enum", None),
    ("phone_interactive", "Interactive", "enum", None),
    ("phone_power_save", "Power save", "enum", None),
    ("phone_ringer_mode", "Ringer mode", "enum", None),
    ("phone_audio_mode", "Audio mode", "enum", None),
    ("phone_is_headphones", "Headphones connected", "enum", None),
    ("phone_is_mic_muted", "Microphone muted", "enum", None),
    ("phone_is_speakerphone_on", "Speakerphone", "enum", None),
    ("phone_is_music_active", "Music active", "enum", None),
    ("phone_volume_music", "Music volume", "num", "%"),
    ("phone_memory_used", "Memory used", "num", "B"),
    ("phone_memory_free", "Memory free", "num", "B"),
    ("phone_storage_internal_free", "Internal storage free", "num", "B"),
    ("phone_storage_internal_total", "Internal storage total", "num", "B"),
    ("phone_storage_external_free", "External storage free", "num", "B"),
    ("phone_storage_external_total", "External storage total", "num", "B"),
    ("phone_data_tx", "Data sent", "num", "B"),
    ("phone_data_rx", "Data received", "num", "B"),
    ("phone_sim_carrier", "SIM carrier", "enum", None),
    ("phone_sim_country", "SIM country", "enum", None),
    ("phone_android_os_version", "Android version", "enum", None),
    ("phone_android_os_security_patch", "Security patch", "enum", None),
    ("phone_time_zone", "Time zone", "enum", None),
    ("phone_last_reboot", "Last reboot", "num", None),
    ("phone_steps", "Steps", "num", "steps"),
    ("phone_activity", "Activity", "enum", None),
    ("phone_location_lat", "Location latitude", "num", "deg"),
    ("phone_location_lon", "Location longitude", "num", "deg"),
    ("phone_light", "Light", "num", "lx"),
    ("phone_proximity", "Proximity", "num", "cm"),
    ("phone_pressure", "Pressure", "num", "hPa"),
]

# Locally computed aggregate sensors (refreshDerivedSensors in TelemetryService):
# never read from a channel, always available while the app runs.
DERIVED_SENSORS = [
    ("windows_state", "Windows open count", "num", None),
    ("doors_state", "Doors open count", "num", None),
    ("windows_all_state", "Windows all closed", "enum", None),
    ("doors_all_state", "Doors all closed", "enum", None),
    ("doors_all_lock", "Doors all locked", "enum", None),
]

# Universal sensors read from Voyah (not in the shared CAN SIGNAL_REGISTRY).
VOYAH_ONLY_SENSORS = [
    ("battery_remaining_charge_time", "Battery remaining charge time", "num", "min"),
    ("avg_speed", "Average speed", "num", "km/h"),
    ("avg_power", "Average power", "num", "kW"),
    ("energy_recovery_gear", "Energy recovery gear", "enum", None),
    ("energy_flow", "Energy flow", "enum", None),
    ("charge_voltage", "Onboard charger output voltage", "num", "V"),
    ("charge_current", "Onboard charger charge current", "num", "A"),
    ("ac_charge_state", "AC charging state", "enum", None),
    ("dc_charge_state", "DC charging state", "enum", None),
    ("ac_charge_connected", "AC charging connector status", "enum", None),
    ("dc_charge_connected", "DC charging connector status", "enum", None),
    ("charge_port_flap", "Charging port cap status", "enum", None),
    ("wireless_charge_state", "Wireless phone charger status", "enum", None),
    ("trip_distance", "Trip distance", "num", "km"),
    ("pm25", "Cabin PM2.5 particulate level", "num", "µg/m³"),
    ("clean_air_level", "Air purification level", "enum", None),
    ("trans_oil_temp", "Transmission oil temperature", "num", "°C"),
    ("ambient_light_color", "Ambient light colour", "enum", None),
    ("ambient_light_brightness", "Ambient light brightness", "num", "%"),
    ("ready_lamp", "EV ready indicator", "enum", None),
    ("window_fl_position", "Front-left window position", "num", "%"),
    ("window_fr_position", "Front-right window position", "num", "%"),
    ("window_rl_position", "Rear-left window position", "num", "%"),
    ("window_rr_position", "Rear-right window position", "num", "%"),
    ("vehicle_locked", "Vehicle locked feedback", "enum", None),
    ("driver_seat_massage", "Driver seat massage", "enum", None),
    ("passenger_seat_massage", "Passenger seat massage", "enum", None),
    ("rear_left_seat_massage", "Rear-left seat massage", "enum", None),
    ("rear_right_seat_massage", "Rear-right seat massage", "enum", None),
    ("odometer", "Odometer", "num", "km"),
    ("fuel_consumption_avg", "Fuel consumption (average)", "num", "L/100km"),
    ("acc_status", "ACC status", "enum", None),
    ("handbrake_state", "Handbrake status", "enum", None),
    ("vehicle_key_state", "Vehicle key state", "enum", None),
    ("vehicle_scene_mode", "Vehicle scene mode", "enum", None),
    ("engine_status", "Engine status", "enum", None),
    ("brake_fluid_status", "Brake fluid status", "enum", None),
    ("engine_fluid_level", "Engine fluid level", "enum", None),
    ("wiper_fluid_level", "Wiper fluid level", "enum", None),
    ("alarm_state", "Alarm state", "enum", None),
    ("reverse", "Reverse", "enum", None),
    ("baro_pressure", "Barometric pressure", "num", "hPa"),
    ("charge_pile_auth_state", "Charge pile auth state", "enum", None),
    ("plug_connect_state", "Plug connection state", "enum", None),
    ("discharge_connect_state", "Discharge connection state", "enum", None),
    ("obc_discharge_switch", "OBC discharge switch", "enum", None),
    ("bms_vehicle_mode", "BMS vehicle mode", "enum", None),
    ("bms_soc_status", "BMS SOC status", "enum", None),
    ("energy_flow_level", "Energy flow level", "num", "%"),
    ("dms_weary_level", "DMS fatigue level", "num", None),
    ("dms_distract_level", "DMS distraction level", "num", None),
    ("tsr_speed_limit", "TSR speed limit", "num", "km/h"),
    ("fcw_status", "FCW status", "enum", None),
    ("aeb_status", "AEB status", "enum", None),
    ("apa_avm_state", "APA/AVM state", "enum", None),
    ("sunroof_position", "Sunroof position", "num", "%"),
    ("sunshade_position", "Sunshade position", "num", "%"),
    ("main_board_temp", "Main board temperature", "num", "°C"),
    ("driver_seat_massage_level", "Driver massage level", "num", None),
    ("passenger_seat_massage_level", "Passenger massage level", "num", None),
    ("rear_left_seat_massage_level", "Rear-left massage level", "num", None),
    ("rear_right_seat_massage_level", "Rear-right massage level", "num", None),
    ("door_unlock_mode", "Door unlock mode", "enum", None),
    ("tailgate_lock_enable", "Tailgate lock enable", "enum", None),
    ("ambient_light_switch", "Ambient light switch", "enum", None),
]

# Sensors supplied outside the CAN SIGNAL_REGISTRY: app metadata injected by
# TelemetryService (app_version, Wi-Fi via WifiManager), the HA-side connectivity
# flag (online), the real OBD VIN (ObdWorker mode 09 PID 02 / UDS F190) and the
# traction (HV) pack measurements of the BYD Cloud source.
EXTRA_SENSORS = [
    # (key, english, type, unit, channel, descriptor)
    ("app_version", "App version", "enum", None, "system", {"field": "app_version"}),
    ("wifi_ssid", "WiFi SSID", "enum", None, "system", {"field": "wifi_ssid"}),
    ("wifi_bssid", "WiFi BSSID", "enum", None, "system", {"field": "wifi_bssid"}),
    ("wifi_rssi", "WiFi RSSI", "num", "dBm", "system", {"field": "wifi_rssi"}),
    ("online", "Online", "enum", None, "system", {"field": "online"}),
    ("vin", "VIN", "enum", None, "obd", {"pid": "0902"}),
    ("traction_battery_voltage", "Traction battery voltage", "num", "V",
     "byd_cloud", {"field": "traction_battery_voltage"}),
    ("traction_battery_current", "Traction battery current", "num", "A",
     "byd_cloud", {"field": "traction_battery_current"}),
]

# Standard OBD-II mode-01 PIDs for keys already present in SIGNAL_REGISTRY.
# Sync with ObdPidCodec.PID_TO_KEY (vehicle/ObdPidCodec.java).
OBD_PIDS = {
    "engine_rpm": "010C",
    "speed": "010D",
    "engine_coolant_temp": "0105",
    "accel_pedal": "0111",
    "engine_load": "0104",
    "intake_air_temp": "010F",
    "maf": "0110",
    "fuel_level": "012F",
    "ambient_temp": "0146",
    "engine_oil_temp": "015C",
    "fuel_rate": "015E",
    "baro_pressure": "0133",
}

# Sensors readable on any car (system/device + cross-brand), excluded from
# car-profile scoring (see car_profiles.json generic_sensors).
GENERIC_SENSORS = [
    "device_battery", "device_pressure", "system_media_volume",
    "location_lat", "location_lon", "location_speed", "location_bearing",
    "location_altitude", "location_accuracy", "location_provider",
    "screen_width", "screen_height", "ui_config_version", "weather",
    "wifi_state", "bluetooth_state", "bluetooth_signal",
    "month", "day", "hour", "minute", "second",
    "soc", "range", "engine_coolant_temp",
    "app_version", "wifi_ssid", "wifi_bssid", "wifi_rssi", "online",
    "vin", "traction_battery_voltage", "traction_battery_current",
] + [k for k, _, _, _ in PHONE_SENSORS]

# Voyah VehicleState parameter names for existing integration keys only
# (source: info/brands/voyah/VOYAH_FIRMWARE_ANALYSIS.md, section 4).
# Sync with VoyahChannel.VOYAH_PARAMS (vehicle/VoyahChannel.java).
VOYAH_PARAMS = {
    "engine_coolant_temp": "ENG_COOLANT_TEMP",
    "soc": "BMS_SOC_DISPLAY",
    "range": "PDCM_REMAINING_MILEAGE_STANDARD",
    "powertrain_mode": "TravelProgramme",
    "low_beam": "HEAD_LIGHT_STATUS",
    "high_beam": "HIGH_BEAM",
    "drl": "DaytimeRunninglights",
    "front_fog": "FRONT_FOG_LIGHT",
    "rear_fog": "REAR_FOG_LIGHT",
    "brake_pedal": "BRAKE_PEDAL_STATUS",
    "accel_pedal": "ACCEL_PEDAL_POSITION",
    "charging_state": "CHARGE_STATE",
    "charge_gun_state": "CHARGE_GUN_UNLOCK_SET",
    "ac_state": "AC_CLIMATE_SW_REQ",
    "front_wiper_speed": "FRONT_WIPER",
    "rear_left_door": "DOOR_POSITION_STATUS_RL",
    "rear_right_door": "DOOR_POSITION_STATUS_RR",
    "rear_left_door_lock": "DOOR_WORK_STATUS_RL",
    "rear_right_door_lock": "DOOR_WORK_STATUS_RR",
    "driver_seat_heat": "FRONT_SEAT_HEATING_SWITCH_LEFT",
    "passenger_seat_heat": "FRONT_SEAT_HEATING_SWITCH_RIGHT",
    "driver_seat_vent": "FRONT_SEAT_VENTILATION_SWITCH_LEFT",
    "passenger_seat_vent": "FRONT_SEAT_VENTILATION_SWITCH_RIGHT",
    "rear_left_seat_heat": "REAR_SEAT_HEATING_SWITCH_LEFT",
    "rear_right_seat_heat": "REAR_SEAT_HEATING_SWITCH_RIGHT",
    "steering_wheel_heat": "STEERING_WHEEL_HEATING_SWITCH",
    "rear_defrost": "REAR_WINDOWN_HEAT_STATUS",
    "charge_rate": "CHARGE_RATE",
    "mirror_fold": "REAR_MIRROR_FOLD_SET",
    "speed": "GW_ESC_VEHSPD",
    "gear": "TGS_LEVER",
    "driver_seatbelt": "acu_driverSeatBeltSts",
    "passenger_seatbelt": "acu_passengerSeatBeltSts",
    "sunroof": "SUNROOF_OPEN_PERCENT",
    "sunshade": "ROLL_OPEN_PERCENT",
    "window_fl": "BCM_FLWindowHorizontalSts",
    "window_fr": "BCM_FRWindowHorizontalSts",
    "window_rl": "BCM_RLWindowHorizontalSts",
    "window_rr": "BCM_RRWindowHorizontalSts",
    "fuel_charge_flap": "FUEL_PORT_CAP_STS",
    "sidelights": "POSITION_LAMP_SWITCH",
    "left_turn": "LEFT_DIRECTION_LIGHT",
    "right_turn": "RIGHT_DIRECTION_LIGHT",
    "hazard": "WARNING_LIGHT",
    "cruise_switch": "CRUISE_CONTROL",
    "acc_cruise_state": "IACC_OR_ACC_STATUS",
    "lane_keep_state": "LKSStatus",
    "auto_hold": "EPB_PARK_STATUS",
    "total_energy": "ENERGY_CON_SUM_AV",
    "drive_mode": "BCM_DRIVEMODE_CHANGE",
    "handbrake_state": "EPB_PARK_STATUS",
    "battery_remaining_charge_time": "BMS_REMAIN_CHARGE_TIME",
    "avg_speed": "AVG_SPEED",
    "avg_power": "AVG_POWER",
    "energy_recovery_gear": "ENERGY_RECOVERY_GEAR",
    "energy_flow": "ENERGY_FLOW",
    "charge_voltage": "OBC_CHARGE_VOLTAGE",
    "charge_current": "OBC_CHARGE_CURRENT",
    "ac_charge_state": "BMS_AC_CHARGE_STAT",
    "dc_charge_state": "BMS_DC_CHARGE_STAT",
    "ac_charge_connected": "AC_CHARG_CONNECT_STS",
    "dc_charge_connected": "DC_CHARG_CONNECT_STS",
    "charge_port_flap": "CHRG_PORT_CAP_STS",
    "wireless_charge_state": "WCM_CHARGE_STATUS",
    "trip_distance": "ODO_THISTIME",
    "pm25": "PM25_STS",
    "clean_air_level": "CLEAN_AIR_LEVEL",
    "trans_oil_temp": "TRANS_OIL_TEMP",
    "ambient_light_color": "VEHICLE_AMBIENT_LIGHT_COLOR",
    "ambient_light_brightness": "VEHICLE_AMBIENT_LIGHT_BRIGHTNESS_LEVEL",
    "ready_lamp": "READY_LAMP",
    "window_fl_position": "BCM_FLWindowHorizontalSts",
    "window_fr_position": "BCM_FRWindowHorizontalSts",
    "window_rl_position": "BCM_RLWindowHorizontalSts",
    "window_rr_position": "BCM_RRWindowHorizontalSts",
    "vehicle_locked": "VEHICLE_LOCKED_FED",
    "driver_seat_massage": "FRONT_SEAT_MASS_SWITCH_LEFT",
    "passenger_seat_massage": "FRONT_SEAT_MASS_SWITCH_RIGHT",
    "rear_left_seat_massage": "REAR_SEAT_MASS_SWITCH_LEFT",
    "rear_right_seat_massage": "REAR_SEAT_MASS_SWITCH_RIGHT",
    "baro_pressure": "BARO_PRESSURE",
    "charge_pile_auth_state": "CHARGE_PILE_AUTH_STS",
    "plug_connect_state": "PLUG_CONNECT_STS",
    "discharge_connect_state": "DISCHARG_CONNECT_STS",
    "obc_discharge_switch": "OBC_DISCHARGE_SWITCH",
    "bms_vehicle_mode": "BMS_VEH_MODE",
    "bms_soc_status": "BMS_BATT_SOC_STATUS",
    "energy_flow_level": "ENERGY_FLOW_LEVEL",
    "dms_weary_level": "DMS_WEARY_LEVEL_STS",
    "dms_distract_level": "DMS_DISTRACT_LEVEL_STS",
    "tsr_speed_limit": "TSR_SPEED_LIMIT",
    "fcw_status": "FCW_STATUS",
    "aeb_status": "AEB_STATUS",
    "apa_avm_state": "APA_AVM_STS",
    "sunroof_position": "BCM_SUNROOF_POSITION",
    "sunshade_position": "BCM_SUNSHADE_POSITION",
    "main_board_temp": "MAIN_BOARD_TEMP",
    "driver_seat_massage_level": "FRONT_SEAT_MASS_INTEN_LEFT",
    "passenger_seat_massage_level": "FRONT_SEAT_MASS_INTEN_RIGHT",
    "rear_left_seat_massage_level": "REAR_SEAT_MASS_INTEN_LEFT",
    "rear_right_seat_massage_level": "REAR_SEAT_MASS_INTEN_RIGHT",
    "door_unlock_mode": "DOOR_UNLOCK_MODE",
    "tailgate_lock_enable": "TAILGATEDOORLOCK_ENABLE_SWITCH",
    "ambient_light_switch": "VEHICLE_AMBIENT_LIGHT_SWITCH",
}

# Voyah read-only sensors exposed by no-argument ICanBusService getters rather
# than VehicleState constants (source: VOYAH_FIRMWARE_ANALYSIS.md section 8.2,
# tsrman/voyah-telemetry-demo). Sync with VoyahChannel.VOYAH_METHODS.
VOYAH_METHOD_PARAMS = {
    "outside_temp": "getAmbientTemperature",   # int, °C
    "ambient_temp": "getAmbientTemperature",   # int, °C
    "odometer": "getSecondaryOdometer",        # long, total mileage
    "fuel_consumption_avg": "getComprehensiveFuelConsumption",
    "acc_status": "getAccStatus",
    "vehicle_scene_mode": "getVehicleSceneMode",
    "engine_status": "getEngineStatus",
    "engine_rpm": "getEngineSpeed",
    "engine_coolant_temp": "getEngineTemperature",
    "fuel_rate": "getInstantFuelConsumption",
    "rain_amount": "getRainfallLevel",
    "handbrake_state": "getHandBrakeStatus",
    "brake_fluid_status": "getBrakeFluidStatus",
    "engine_fluid_level": "getEngineFluidStatus",
    "wiper_fluid_level": "getWiperFluidStatus",
}

# Voyah climate values reachable only through the separate AirCondition model
# (info/brands/voyah/aircondition_methods.txt). Best-effort: read from the
# object returned by ICanBusService.getAirConditionState() when it yields one.
# Sync with VoyahChannel.VOYAH_AC_METHODS.
VOYAH_AC_PARAMS = {
    "cabin_temp": "getAirTempInCar",
    "outside_temp": "getAirTempOutCar",
    "ambient_temp": "getAirTempOutCar",
    "fan_speed": "getAirWindSpeed",
    "ac_recirculation": "getAirCirculationStatus",
    "ac_airflow_mode": "getAirFrontMode",
    "ac_state": "getAirACStatus",
    "pm25": "getAirPm2_5",
}

# Voyah keys reachable through the separate ICarSignalService getters.
# Sync with VoyahChannel.VOYAH_SIGNAL_METHODS.
VOYAH_SIGNAL_PARAMS = {
    "driver_door": "getLFDoorState",
    "reverse": "getReverseState",
    "vehicle_key_state": "getCarKeyStatus",
    "alarm_state": "getAlarmState",
    "sidelights": "getSideLightStatus",
}

# Keys where ICarSignal is authoritative (overrides a vs/method that returns -1).
VOYAH_SIGNAL_FIRST = {"sidelights"}

# Read-only values from the direct ICanBusService Binder snapshots.
# Sync with VoyahDirectReader.valueFor().
VOYAH_DIRECT_PARAMS = {
    "driver_door": "door_front_left",
    "passenger_door": "door_front_right",
    "rear_left_door": "door_rear_left",
    "rear_right_door": "door_rear_right",
    "trunk": "door_trunk",
    "fuel_level": "fuel_percent",
    "battery_12v_voltage": "battery_12v",
}

# Raw ICanBusService read transactions, synced with VoyahChannel.VOYAH_RAW_TX.
VOYAH_RAW_TX = {
    "soc": (71, "float"),
    "speed": (26, "int"),
    "ambient_temp": (7, "int"),
    "outside_temp": (7, "int"),
    "fuel_rate": (15, "int"),
    "powertrain_mode": (43, "int"),
}

# Keys whose raw transaction is authoritative for probing (matches the runtime
# TX_FIRST order for speed; powertrain_mode's VehicleState constant is dead -1).
VOYAH_TX_FIRST = {"speed", "powertrain_mode"}

# Deep-probe canaries: one entry per (kind, param) with 1..5 sample sensor keys.
# `kind` matches the runtime method dispatcher (VoyahChannel primitives).
VOYAH_METHOD_CANARIES = [
    ("voyah_state", "GW_ESC_VEHSPD", ["speed"]),
    ("voyah_state", "TGS_LEVER", ["gear"]),
    ("icanbus_getter", "getEngineSpeed", ["engine_rpm"]),
    ("icanbus_getter", "getInstantFuelConsumption", ["fuel_rate"]),
    ("icanbus_getter", "getAmbientTemperature", ["outside_temp"]),
    ("icanbus_getter", "getRainfallLevel", ["rain_amount"]),
    ("icanbus_getter", "getBatteryRemainingCapacity", ["battery_capacity"]),
    ("icarsignal_getter", "getVoltageState", ["battery_12v_voltage"]),
    ("icarsignal_getter", "getBatteryLevel", ["soc"]),
    ("icarsignal_getter", "getHeadLampStatus", ["low_beam"]),
    ("icarsignal_getter", "getVehicleSpeed", ["speed"]),
    ("icarsignal_getter", "getLightSensorLevel", ["ambient_light_brightness"]),
    ("icarsignal_getter", "getCarKeyStatus", ["vehicle_key_state"]),
    ("icarsignal_getter", "getSideLightStatus", ["sidelights"]),
    ("icarsignal_getter", "getAlarmState", ["alarm_state"]),
    ("aircondition_getter", "getAirTempInCar", ["cabin_temp"]),
    ("aircondition_getter", "getAirTempOutCar", ["outside_temp"]),
    ("aircondition_getter", "getAirWindSpeed", ["fan_speed"]),
    ("aircondition_getter", "getAirPMStatus", ["pm25"]),
    ("raw_tx", "15:int", ["fuel_rate"]),
]

def parse_signal_registry():
    text = open(os.path.join(JAVA, "CANDataReader.java"), encoding="utf-8").read()
    block = re.search(r"SIGNAL_REGISTRY\s*=\s*\{(.*?)\};", text, re.S).group(1)
    return re.findall(r'\{\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*"(num|enum)"\s*\}', block)

DECODER_IDS = {
    "ParamDecoder.INT_RAW": 0,
    "ParamDecoder.INT_DIV10": 1,
    "ParamDecoder.INT_SCALED": 2,
    "ParamDecoder.INT_PERCENT": 3,
    "ParamDecoder.INT_ENUM": 4,
    "ParamDecoder.INT_TEMP_C": 5,
    "ParamDecoder.INT_TEMP_C_OFS40": 6,
    "ParamDecoder.INT_KPA": 7,
    "ParamDecoder.FLOAT_VOLT": 8,
    "ParamDecoder.FLOAT_PERCENT": 9,
    "ParamDecoder.FLOAT_KW": 10,
    "ParamDecoder.FLOAT_KWH": 11,
}

def parse_native_signals():
    text = open(os.path.join(JAVA, "NativeSignalMap.java"), encoding="utf-8").read()
    out = {}
    # Primary table: add(m, "key", device, fid, transact, decoder, scale)
    for m in re.finditer(
        r'add\(\s*m\s*,\s*"([^"]+)"\s*,\s*(-?\d+)\s*,\s*(-?\d+)\s*,\s*(-?\d+)\s*,\s*([^,]+?)\s*,\s*([\d.]+)\s*\)',
        text):
        key, device, fid, transact, decoder, scale = m.groups()
        out[key] = {"device": int(device), "fid": int(fid),
                    "transact": int(transact), "decoder": DECODER_IDS.get(decoder.strip(), 0),
                    "scale": float(scale)}
    # Fallback table: m.put("key", new FidEntry("key", device, fid, transact, decoder, scale)).
    # The fallback is applied at runtime (getFallbackFid); the registry keeps the primary fid.
    for m in re.finditer(
        r'm\.put\(\s*"([^"]+)"\s*,\s*new FidEntry\(\s*"[^"]+"\s*,\s*(-?\d+)\s*,\s*(-?\d+)\s*,\s*(-?\d+)\s*,\s*([^,]+?)\s*,\s*([\d.]+)\s*\)\s*\)',
        text):
        key, device, fid, transact, decoder, scale = m.groups()
        out.setdefault(key, {"device": int(device), "fid": int(fid),
                    "transact": int(transact), "decoder": DECODER_IDS.get(decoder.strip(), 0),
                    "scale": float(scale)})
    return out

# Universal core sensors — the open contract every source/app should provide
# when possible; the rest of the registry is source-specific (extended).
CORE_SENSORS = {
    "speed", "soc", "range", "power_state", "charging_state", "engine_rpm", "gear",
    "location_lat", "location_lon", "location_speed", "location_bearing",
    "location_altitude", "location_accuracy", "location_provider", "device_battery",
    "driver_door", "passenger_door", "rear_left_door", "rear_right_door",
    "bonnet", "trunk", "sunroof",
    "window_fl", "window_fr", "window_rl", "window_rr",
    "driver_door_lock", "passenger_door_lock", "rear_left_door_lock",
    "rear_right_door_lock", "remote_lock_state",
    "ac_state", "outside_temp",
}

# Canonical channel priority order (sync with SourceManager/ResearchUiModel).
CHANNELS_PRIORITY = ["system", "dumpsys", "adb", "diplus", "voyah",
                     "obd", "diplus_push", "byd_cloud", "phone"]

def voyah_descriptor(key):
    """Voyah read descriptor for a registry key, or None when unreadable."""
    if key == "odometer":
        return {"odometer": True}
    if key == "range":
        return {"odometer_range": True}
    if key in VOYAH_TX_FIRST and key in VOYAH_RAW_TX:
        code, kind = VOYAH_RAW_TX[key]
        return {"tx": "%d:%s" % (code, kind)}
    if key in VOYAH_SIGNAL_FIRST:
        first = VOYAH_SIGNAL_PARAMS.get(key)
        if first:
            return {"signal": first}
    direct = VOYAH_DIRECT_PARAMS.get(key)
    if direct:
        return {"direct": direct}
    # Prefer a callable getter for probing: VehicleState constants on some
    # firmwares are dead (-1) while the getter still returns a value.
    method = VOYAH_METHOD_PARAMS.get(key)
    if method:
        return {"method": method}
    ac = VOYAH_AC_PARAMS.get(key)
    if ac:
        return {"ac": ac}
    vs = VOYAH_PARAMS.get(key)
    if vs:
        return {"vs": vs}
    signal = VOYAH_SIGNAL_PARAMS.get(key)
    if signal:
        return {"signal": signal}
    tx = VOYAH_RAW_TX.get(key)
    if tx:
        return {"tx": "%d:%s" % tx}
    return None


def build_sensors():
    rows = parse_signal_registry()
    native = parse_native_signals()
    sensors = []
    for chinese, english, key, stype in rows:
        channels = {
            "diplus": {"name": chinese},
            "adb": native.get(key),
            "dumpsys": None,
            "system": None,
            "obd": None,
            "diplus_push": None,
            "byd_cloud": None,
            "phone": None,
        }
        if key in OBD_PIDS:
            channels["obd"] = {"pid": OBD_PIDS[key]}
        voyah = voyah_descriptor(key)
        expected = ["byd_generic"]
        if voyah:
            channels["voyah"] = voyah
            expected.append("voyah_generic")
        sensors.append({
            "key": key, "label_en": SENSOR_LABELS["en"].get(key, english),
            "label_ru": SENSOR_LABELS["ru"].get(key, english),
            "type": stype, "unit": None,
            "core": key in CORE_SENSORS,
            "category": SIGNAL_CATEGORIES.get(key, "other"),
            "channels": channels, "expected_on": expected,
        })
    for key, english, stype, unit in GPS_SENSORS + DEVICE_SENSORS + DERIVED_SENSORS:
        sensors.append({
            "key": key, "label_en": SENSOR_LABELS["en"].get(key, english),
            "label_ru": SENSOR_LABELS["ru"].get(key, english),
            "type": stype, "unit": unit,
            "core": key in CORE_SENSORS,
            "category": SIGNAL_CATEGORIES.get(key, "other"),
            "channels": {k: None for k in
                ["diplus", "adb", "dumpsys", "obd", "voyah", "diplus_push", "byd_cloud", "phone"]}
                | {"system": {"field": key}},
            "expected_on": ["system"],
        })
    for key, english, stype, unit in VOYAH_ONLY_SENSORS:
        channels = {k: None for k in
            ["diplus", "adb", "dumpsys", "obd", "diplus_push", "byd_cloud", "system", "phone"]}
        channels["voyah"] = voyah_descriptor(key)
        if key in OBD_PIDS:
            channels["obd"] = {"pid": OBD_PIDS[key]}
        sensors.append({
            "key": key, "label_en": SENSOR_LABELS["en"].get(key, english),
            "label_ru": SENSOR_LABELS["ru"].get(key, english),
            "type": stype, "unit": unit,
            "core": False,
            "category": SIGNAL_CATEGORIES.get(key, "other"),
            "channels": channels,
            "expected_on": ["voyah_generic"],
        })
    for key, english, stype, unit, channel, descriptor in EXTRA_SENSORS:
        channels = {k: None for k in
            ["diplus", "adb", "dumpsys", "obd", "voyah", "diplus_push", "byd_cloud", "system", "phone"]}
        channels[channel] = descriptor
        sensors.append({
            "key": key, "label_en": SENSOR_LABELS["en"].get(key, english),
            "label_ru": SENSOR_LABELS["ru"].get(key, english),
            "type": stype, "unit": unit,
            "core": key in CORE_SENSORS,
            "category": SIGNAL_CATEGORIES.get(key, "other"),
            "channels": channels,
            "expected_on": ["system" if channel == "system" else "byd_generic"],
        })
    for key, english, stype, unit in PHONE_SENSORS:
        sensors.append({
            "key": key, "label_en": SENSOR_LABELS["en"].get(key, english),
            "label_ru": SENSOR_LABELS["ru"].get(key, english),
            "type": stype, "unit": unit,
            "core": False,
            "category": SIGNAL_CATEGORIES.get(key, "other"),
            "channels": {k: None for k in
                ["diplus", "adb", "dumpsys", "obd", "voyah", "diplus_push", "byd_cloud", "system"]}
                | {"phone": {"field": key}},
            "expected_on": ["phone"],
        })
    return sensors

def build_methods():
    out = []
    for kind, param, canaries in VOYAH_METHOD_CANARIES:
        out.append({
            "id": "voyah:%s:%s" % (kind, param),
            "channel": "voyah", "kind": kind, "param": param,
            "canaries": canaries,
        })
    return out


def build_profiles(sensor_keys):
    voyah_keys = sorted(set(VOYAH_PARAMS) | set(VOYAH_METHOD_PARAMS)
                        | set(VOYAH_AC_PARAMS) | set(VOYAH_SIGNAL_PARAMS)
                        | set(VOYAH_DIRECT_PARAMS))
    return [
        {"id": "byd_generic", "label": "BYD (generic)", "key_channel": "diplus",
         "expected_sensors": list(sensor_keys), "base_channels": ["diplus", "adb"]},
        {"id": "song_pro_2022", "label": "BYD Song Pro 2022", "key_channel": "diplus",
         "expected_sensors": list(sensor_keys), "base_channels": ["diplus", "adb"]},
        {"id": "voyah_generic", "label": "Voyah (read-only)", "key_channel": "voyah",
         "expected_sensors": voyah_keys, "base_channels": ["voyah"]},
    ]

def build_commands():
    nc = json.load(open(os.path.join(ASSETS, "native_commands.json"), encoding="utf-8"))
    scm = json.load(open(os.path.join(ASSETS, "sensor_command_map.json"), encoding="utf-8"))
    cmd_to_sensor = {}
    for m in scm.get("mappings", []):
        sk = m["sensor_key"]
        for c in m["commands"]:
            cmd_to_sensor[c["command_id"]] = sk
    NATIVE_KEYS = ("dev", "fid", "value", "valueMap", "valueExpr", "min", "max", "verify")

    def norm_native(n):
        if isinstance(n, list):
            return [{k: e.get(k) for k in NATIVE_KEYS} for e in n]
        if isinstance(n, dict):
            return {k: n.get(k) for k in NATIVE_KEYS}
        return None

    def native_has_param(n):
        entries = n if isinstance(n, list) else ([n] if isinstance(n, dict) else [])
        return any(("valueExpr" in e or "min" in e) for e in entries)

    commands = []
    for cid, spec in nc.get("commands", {}).items():
        native = spec.get("native")
        diplus = spec.get("diplus")
        param = None
        if native_has_param(native):
            entries = native if isinstance(native, list) else ([native] if isinstance(native, dict) else [])
            mins = [e.get("min") for e in entries if e.get("min") is not None]
            maxs = [e.get("max") for e in entries if e.get("max") is not None]
            param = {"min": min(mins) if mins else None,
                     "max": max(maxs) if maxs else None, "step": 1}
        channels = {"diplus": None, "adb": None}
        if diplus and diplus.get("chinese"):
            channels["diplus"] = {"command": diplus["chinese"]}
        if native:
            channels["adb"] = norm_native(native)
        commands.append({
            "id": cid,
            "label_en": cid,
            "label_ru": cid,
            "state_sensor": cmd_to_sensor.get(cid),
            "param": param,
            "channels": channels,
        })
    return commands

def main():
    sensors = build_sensors()
    keys = [s["key"] for s in sensors]
    out_s = {"version": 1, "channels_priority": CHANNELS_PRIORITY,
             "methods": build_methods(), "sensors": sensors}
    out_p = {"version": 2, "generic_sensors": GENERIC_SENSORS, "profiles": build_profiles(keys)}
    out_c = {"version": 1, "commands": build_commands()}
    with open(os.path.join(ASSETS, "sensors_registry.json"), "w", encoding="utf-8") as f:
        json.dump(out_s, f, ensure_ascii=False, indent=2)
    with open(os.path.join(ASSETS, "car_profiles.json"), "w", encoding="utf-8") as f:
        json.dump(out_p, f, ensure_ascii=False, indent=2)
    with open(os.path.join(ASSETS, "commands_registry.json"), "w", encoding="utf-8") as f:
        json.dump(out_c, f, ensure_ascii=False, indent=2)
    print(f"sensors={len(sensors)} profiles={len(out_p['profiles'])} commands={len(out_c['commands'])}")

if __name__ == "__main__":
    main()
