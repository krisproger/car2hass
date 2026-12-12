"""Device tracker platform for CARTelemetry — GPS location."""

try:
    from homeassistant.components.device_tracker.TrackerEntity import TrackerEntity
    from homeassistant.components.device_tracker.const import SourceType
except ImportError:
    from homeassistant.components.device_tracker import TrackerEntity, SourceType
from homeassistant.const import Platform
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.restore_state import RestoreEntity
from homeassistant.helpers.storage import Store
import asyncio
import logging
import time

from .const import DOMAIN

_LOGGER = logging.getLogger(__name__)

from .const import CONF_CAR_NAME, INTEGRATION_VERSION
from .device_info import build_device_info
from . import core
from . import SIGNAL_VEHICLE_DATA_UPDATED, entry_signal, async_replay_state


async def async_setup_entry(hass, config_entry, async_add_entities):
    """Set up device tracker from config entry."""
    async_add_entities([VehicleTracker(config_entry)])


class VehicleTracker(TrackerEntity, RestoreEntity):
    """Track vehicle location via GPS data from the Android app."""

    def __init__(self, config_entry):
        self._entry_id = config_entry.entry_id
        self._car_name = config_entry.data.get(CONF_CAR_NAME, "byd_car")
        self._attr_name = f"{self._car_name} Location"
        self._attr_unique_id = f"{config_entry.entry_id}_tracker"
        self._attr_should_poll = False
        self._attr_icon = "mdi:car"
        self._rotation = None
        self._visual_version = ""
        self._latitude = None
        self._longitude = None
        self._accuracy = 0
        self._last_fix_time = None
        self._attr_extra_state_attributes = {}
        self._attr_available = False
        self._gps_store = None
        self._persist_key = None
        self._sw_version = INTEGRATION_VERSION

    @property
    def device_info(self):
        # Separate device for the tracker (own identifiers): it is a
        # self-contained entity (map, zones, GPS history), but it is linked
        # under the main vehicle device (via_device_id) so both show as one car.
        via = None
        try:
            from homeassistant.helpers import device_registry
            dev_reg = device_registry.async_get(self.hass)
            main = dev_reg.async_get_device_by_identifier(
                (DOMAIN, self._entry_id), self._entry_id
            )
            if main is not None:
                via = main.id
        except Exception:  # noqa: BLE001
            pass
        return build_device_info(
            f"{self._entry_id}_tracker", f"{self._car_name} Tracker", self._sw_version,
            via_device_id=via,
        )

    @property
    def entity_picture(self):
        version = self._rotation if self._rotation is not None else "na"
        return (f"/api/cartelemetry/bearing/{self._entry_id}.svg"
                f"?v={version}-{self._visual_version or '0'}&ver={INTEGRATION_VERSION}")

    def _persist_position(self):
        if self._gps_store is None:
            return
        key = (self._latitude, self._longitude, self._accuracy,
               self._last_fix_time, self._rotation)
        if key == self._persist_key:
            return
        self._persist_key = key
        data = {
            "latitude": self._latitude,
            "longitude": self._longitude,
            "accuracy": self._accuracy,
            "fix_time": self._last_fix_time,
            "rotation": self._rotation,
        }
        self.hass.async_create_task(self._gps_store.async_save(data))

    def _sync_rotation(self):
        store = self.hass.data.get(DOMAIN, {}).get(self._entry_id, {})
        data = store.get("data") or {}
        rotation = core.bearing_rotation(data)
        visual = core.vehicle_visual_attributes(
            data, now=time.time(), last_seen=store.get("signal_last_seen") or {}
        )
        visual_version = core.vehicle_visual_version(visual)
        current_attrs = dict(self._attr_extra_state_attributes or {})
        changed = (rotation is not None and rotation != self._rotation)
        if rotation is not None:
            self._rotation = rotation
        self._visual_version = visual_version
        attrs = dict(current_attrs)
        if self._rotation is None:
            attrs.pop("rotation", None)
        else:
            attrs["rotation"] = self._rotation
        if attrs != current_attrs:
            changed = True
        self._attr_extra_state_attributes = attrs
        self._persist_position()
        return changed

    @property
    def latitude(self):
        return self._latitude

    @property
    def longitude(self):
        return self._longitude

    @property
    def location_accuracy(self):
        return self._accuracy

    @property
    def source_type(self):
        return SourceType.GPS

    async def async_added_to_hass(self):
        """Restore previous location and register update via dispatcher."""
        await super().async_added_to_hass()

        self._gps_store = Store(self.hass, 1, f"{DOMAIN}.{self._entry_id}.tracker")
        saved = await self._gps_store.async_load()
        last_state = await self.async_get_last_state()
        _LOGGER.debug("tracker restore: last_state=%s saved=%s",
                      bool(last_state), isinstance(saved, dict))
        if last_state:
            attrs = last_state.attributes
            try:
                lat = attrs.get("latitude")
                lon = attrs.get("longitude")
                if lat is not None and lon is not None:
                    self._latitude = float(lat)
                    self._longitude = float(lon)
                    self._accuracy = float(attrs.get("gps_accuracy", 0))
                    self._attr_available = True
                rotation = attrs.get("rotation")
                if rotation is not None:
                    self._rotation = int(round(float(rotation))) % 360
                fix_time = attrs.get("fix_time")
                if fix_time is not None:
                    self._last_fix_time = fix_time
            except (ValueError, TypeError):
                pass
        if isinstance(saved, dict):
            if self._latitude is None:
                try:
                    lat = saved.get("latitude")
                    lon = saved.get("longitude")
                    if lat is not None and lon is not None:
                        self._latitude = float(lat)
                        self._longitude = float(lon)
                        self._accuracy = float(saved.get("accuracy", 0) or 0)
                        self._last_fix_time = saved.get("fix_time")
                        self._attr_available = True
                except (ValueError, TypeError):
                    pass
            if self._rotation is None:
                try:
                    rotation = saved.get("rotation")
                    if rotation is not None:
                        self._rotation = int(round(float(rotation))) % 360
                except (ValueError, TypeError):
                    pass
            if self._last_fix_time is None:
                self._last_fix_time = saved.get("fix_time")
        if self._latitude is not None and self._longitude is not None:
            self._attr_available = True
            if self._last_fix_time is not None:
                extra = dict(getattr(self, "_attr_extra_state_attributes", None) or {})
                extra["fix_time"] = self._last_fix_time
                self._attr_extra_state_attributes = extra
            # Publish the restored point immediately. A later update failure
            # (for example an unrelated picture/rotation issue) must not leave
            # a saved marker unavailable again.
            self.async_write_ha_state()

        async def update():
            # Picture/rotation must never block the coordinate path.
            try:
                self._sync_rotation()
            except Exception as e:  # noqa: BLE001
                _LOGGER.debug("rotation sync failed: %s", e)
            store = self.hass.data.get(DOMAIN, {}).get(self._entry_id, {})
            data = store.get("data", {})
            batch = data.get("batch", [])
            written = False
            throttle = store.get("replay")
            mode = core.select_replay_mode(store.get("options", {}), len(batch))

            # Replay the chronological batch so the map shows the actual path
            # with each point at its collection time instead of jumping straight
            # to the latest coordinate.
            # Prefer the pre-built gps_track; fall back to scanning the batch
            # for payloads stored before the track existed.
            gps_track = data.get("gps_track")
            if gps_track is not None:
                points = gps_track
            else:
                points = []
                for snapshot in batch:
                    gps = snapshot.get("g", {})
                    lat = gps.get("lat")
                    lon = gps.get("lon")
                    if lat is not None and lon is not None:
                        points.append(
                            (snapshot.get("t", 0), lat, lon, gps.get("a", 0))
                        )
            if mode == "latest" and points:
                # History replay collapsed: keep only the last point.
                points = [points[-1]]
            replayed = 0
            for t, lat, lon, acc in points:
                self._latitude = float(lat)
                self._longitude = float(lon)
                try:
                    self._accuracy = float(acc)
                except (ValueError, TypeError):
                    self._accuracy = 0
                self._attr_available = True
                # Bound the car-wide write rate via the shared token bucket.
                if throttle is not None:
                    await throttle.acquire()
                else:
                    replayed += 1
                    if replayed % core.HISTORY_REPLAY_CHUNK == 0:
                        await asyncio.sleep(core.HISTORY_REPLAY_YIELD_SEC)
                async_replay_state(self, t)
                written = True

            # History points above were written at their (past) fix times.
            # ALSO advance the LIVE state with a current-time write: zones and
            # automations key off the tracker's state, and without this write
            # the entity stays stamped at the last fix time (in the past), which
            # is exactly the "map is correct but the zone is stale" symptom.
            if points:
                self._last_fix_time = points[-1][0]
                self.async_write_ha_state()
                written = True

            # A batch without GPS (or a non-batch update) must keep the
            # last known point instead of leaving the map without a marker.
            if not points:
                lat = data.get("latitude")
                lon = data.get("longitude")
                if lat is None or lon is None:
                    signals = data.get("signals", {})
                    lat = signals.get("location_lat")
                    lon = signals.get("location_lon")
                if lat is not None and lon is not None:
                    self._latitude = float(lat)
                    self._longitude = float(lon)
                    try:
                        self._accuracy = float(data.get("accuracy", 0))
                    except (ValueError, TypeError):
                        self._accuracy = 0
                    self._last_fix_time = data.get("fix_timestamp")
                    self._attr_available = True
            self._persist_position()

            av = store.get("app_version", "")
            if av:
                self._sw_version = av
            last_seen = store.get("last_seen")
            if last_seen:
                extra = dict(getattr(self, "_attr_extra_state_attributes", {}))
                extra["last_seen"] = last_seen
                if self._last_fix_time is not None:
                    extra["fix_time"] = self._last_fix_time
                raw_speed = data.get("signals", {}).get("speed")
                if raw_speed is not None:
                    try:
                        extra["speed"] = float(raw_speed)
                    except (ValueError, TypeError):
                        pass
                self._attr_extra_state_attributes = extra
            if not written:
                self.async_write_ha_state()

        self.async_on_remove(
            async_dispatcher_connect(self.hass, entry_signal(self._entry_id), update)
        )
        await update()
