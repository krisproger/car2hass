"""CARTelemetry integration for Home Assistant."""

import html
import json
import logging
import time
from datetime import timedelta
from pathlib import Path
import shutil
import urllib.request
import voluptuous as vol

from aiohttp import web
from homeassistant.components.http import HomeAssistantView
from homeassistant.components.persistent_notification import async_create
from homeassistant.const import Platform
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers.dispatcher import async_dispatcher_send
from homeassistant.helpers.event import async_track_time_interval
from homeassistant.helpers import entity_registry
from homeassistant.helpers.entity_registry import RegistryEntryDisabler
from homeassistant.util import dt as dt_util

from . import core
from .bearing_image import bearing_rotation_for_request, render_bearing_svg
from .card_assets import target_url
from .const import API_VERSION, DOMAIN, INTEGRATION_VERSION
from .const import BINARY_SENSORS, ENUM_SENSORS, NATIVE_SENSORS, NUMERIC_SENSORS
from .const import (
    CONF_HISTORY_REPLAY,
    CONF_REPLAY_RATE,
    DEFAULT_HISTORY_REPLAY,
    DEFAULT_REPLAY_RATE,
    CONF_ADAPTIVE_BACKLOG,
    DEFAULT_ADAPTIVE_BACKLOG,
    CONF_BACKLOG_THRESHOLD,
    DEFAULT_BACKLOG_THRESHOLD,
    CONF_BACKLOG_REPLAY,
    DEFAULT_BACKLOG_REPLAY,
)
from .core import BatchValidationError, QueueFullError

# Keys the integration can actually surface as entities. The persistent
# "seen_signals" set is bounded to these so an authenticated caller cannot grow
# it without limit (and force O(|seen|) registry lookups on every message).
_KNOWN_SIGNAL_KEYS = (
    frozenset(NATIVE_SENSORS) | frozenset(NUMERIC_SENSORS)
    | frozenset(ENUM_SENSORS) | frozenset(BINARY_SENSORS)
)
_MAX_SEEN_SIGNALS = 1000

PLATFORMS = [
    Platform.SENSOR,
    Platform.BINARY_SENSOR,
    Platform.DEVICE_TRACKER,
    Platform.SWITCH,
    Platform.NUMBER,
    Platform.SELECT,
    Platform.BUTTON,
    Platform.LOCK,
    Platform.CLIMATE,
    Platform.ALARM_CONTROL_PANEL,
]

SERVICE_DEVELOPER_INFO = "developer_info"
SERVICE_SEND_COMMAND = "send_command"
SIGNAL_VEHICLE_DATA_UPDATED = f"{DOMAIN}_updated"


def entry_signal(entry_id: str) -> str:
    """Per-entry dispatcher signal so one car's update does not wake every entity
    of every other car (the global signal is kept for discovery listeners)."""
    return f"{DOMAIN}_{entry_id}_updated"


def _schedule_data_dispatch(hass: HomeAssistant, entry_id: str) -> None:
    """Coalesce rapid telemetry POSTs into a single entity fan-out.

    A burst of POSTs overwrites store["data"] with the latest values, so one
    fan-out per debounce window is enough; intermediate batches do not need to
    re-run every entity update. The window is not extended by later POSTs, so
    latency stays bounded by DISPATCH_DEBOUNCE_SEC.
    """
    store = hass.data.get(DOMAIN, {}).get(entry_id)
    if not isinstance(store, dict) or store.get("_dispatch_scheduled"):
        return
    store["_dispatch_scheduled"] = True

    def _fire():
        store["_dispatch_scheduled"] = False
        store["_dispatch_cancel"] = None
        if DOMAIN in hass.data and entry_id in hass.data[DOMAIN]:
            # Each send is isolated: a listener that raises (e.g. a stale
            # phone-discovery callback after a reload) must not prevent the
            # per-entry signal from reaching the actual entities.
            try:
                async_dispatcher_send(hass, SIGNAL_VEHICLE_DATA_UPDATED)
            except Exception:
                _LOGGER.exception("dispatch global signal failed")
            try:
                async_dispatcher_send(hass, entry_signal(entry_id))
            except Exception:
                _LOGGER.exception("dispatch entry signal failed for %s", entry_id)

    store["_dispatch_cancel"] = hass.loop.call_later(
        core.DISPATCH_DEBOUNCE_SEC, _fire
    )


MAX_COMMAND_QUEUE = 50

try:
    from homeassistant.const import MAJOR_VERSION, MINOR_VERSION

    _SUPPORTS_ASYNC_SET_TIMESTAMP = core.supports_async_set_timestamp(
        MAJOR_VERSION, MINOR_VERSION
    )
except ImportError:
    _SUPPORTS_ASYNC_SET_TIMESTAMP = False


def async_replay_state(entity, timestamp):
    """Write entity state at the snapshot's original collection time.

    Home Assistant 2024.6+ accepts a ``timestamp`` argument on
    ``states.async_set``, so replaying a telemetry batch stores each
    intermediate value in history at its real time instead of collapsing
    the batch into the current time. Older versions fall back to the plain
    ``async_write_ha_state`` (current time), preserving the old behavior.
    """
    if _SUPPORTS_ASYNC_SET_TIMESTAMP and timestamp and timestamp > 0:
        calc = entity._async_calculate_state()
        entity.hass.states.async_set(
            entity.entity_id,
            calc.state,
            calc.attributes,
            force_update=entity.force_update,
            timestamp=timestamp,
        )
    else:
        # A missing/zero timestamp must not write history at 1970.
        entity.async_write_ha_state()


async def async_enqueue_command(hass: HomeAssistant, car_name: str, command: str, params: dict | None = None) -> str:
    """Enqueue a command for the Android app to execute.

    Returns the generated command_id.
    Raises ValueError if the integration is not loaded, the car is unknown,
    or the command queue is full.
    """
    if DOMAIN not in hass.data:
        raise ValueError("Integration not loaded")

    entry_id = None
    for eid, store in hass.data[DOMAIN].items():
        if eid.startswith("_"):
            continue
        if store.get("car_name") == car_name:
            entry_id = eid
            break

    if entry_id is None:
        raise ValueError(f"Unknown car_name: {car_name}")

    store = hass.data[DOMAIN][entry_id]
    commands = store.setdefault("commands", [])

    try:
        entry, created = core.enqueue_command(commands, command, params, dt_util.utcnow(), MAX_COMMAND_QUEUE)
    except QueueFullError as err:
        raise ValueError(str(err)) from err

    if not created:
        _LOGGER.debug("Deduplicating command %s for %s", command, car_name)
        return entry["id"]

    _LOGGER.info("Enqueued command %s for %s: %s (queue size: %s)", entry["id"], car_name, command, len(commands))
    return entry["id"]


_LOGGER = logging.getLogger(__name__)

# Track REST view registration across config entry reloads. HA has no public API
# to unregister a view, so we must avoid duplicate registration when the last
# entry is unloaded and a new one is added.
_VIEW_REGISTERED = False

# Safety limits for the incoming REST payload
MAX_BATCH_SNAPSHOTS = 1000

# Sliding-window rate limit for the telemetry POST endpoint (per car)
RATE_LIMIT_WINDOW_SECONDS = 60.0
RATE_LIMIT_MAX_REQUESTS = 100

_BATCH_SCHEMA = vol.Schema(
    {
        vol.Required("car_name"): cv.string,
        vol.Optional("vvn", default=""): cv.string,
        vol.Optional("firmware", default=""): cv.string,
        vol.Optional("app_version", default=""): cv.string,
        vol.Optional("batch", default=[]): vol.All(
            cv.ensure_list,
            vol.Length(max=MAX_BATCH_SNAPSHOTS),
        ),
    },
    extra=vol.ALLOW_EXTRA,
)

def _parse_payload(body: bytes):
    """Parse and validate a telemetry JSON body (runs in an executor)."""
    return _BATCH_SCHEMA(json.loads(body))


_COMMAND_SCHEMA = vol.Schema(
    {
        vol.Required("car_name"): cv.string,
        vol.Required("command"): cv.string,
        vol.Optional("params", default=None): vol.Any(dict, None),
    }
)

_ACK_SCHEMA = vol.Schema(
    {
        vol.Required("command_id"): cv.string,
        vol.Optional("status", default="ok"): cv.string,
        vol.Optional("message", default=""): cv.string,
    }
)


_HEARTBEAT_URL = "https://mytechnic.ru/cartelemetry/api/version/index.php"


async def _heartbeat_ping(hass: HomeAssistant, entry_id: str) -> None:
    """One anonymous contact with the site so unique HA installs are counted."""
    try:
        def _do() -> None:
            req = urllib.request.Request(_HEARTBEAT_URL)
            req.add_header("User-Agent", f"CARTelemetry-Integration/{INTEGRATION_VERSION}")
            req.add_header("X-Car2Hass-Id", f"int:{entry_id}")
            with urllib.request.urlopen(req, timeout=10) as resp:
                resp.read()

        await hass.async_add_executor_job(_do)
    except Exception:  # noqa: BLE001 - site may be unreachable; ignore silently
        pass


async def async_setup_entry(hass: HomeAssistant, entry):
    """Set up CARTelemetry from a config entry."""
    hass.data.setdefault(DOMAIN, {})
    hass.data[DOMAIN][entry.entry_id] = {
        "data": {},
        "car_name": entry.data.get("car_name", "byd_car"),
        "vvn": "",
        "firmware": "",
        "last_seen": None,
        "commands": [],
        # Effective performance options (config entry options with defaults).
        "options": {
            CONF_HISTORY_REPLAY: entry.options.get(
                CONF_HISTORY_REPLAY, DEFAULT_HISTORY_REPLAY
            ),
            CONF_REPLAY_RATE: entry.options.get(CONF_REPLAY_RATE, DEFAULT_REPLAY_RATE),
            CONF_ADAPTIVE_BACKLOG: entry.options.get(
                CONF_ADAPTIVE_BACKLOG, DEFAULT_ADAPTIVE_BACKLOG
            ),
            CONF_BACKLOG_THRESHOLD: entry.options.get(
                CONF_BACKLOG_THRESHOLD, DEFAULT_BACKLOG_THRESHOLD
            ),
            CONF_BACKLOG_REPLAY: entry.options.get(
                CONF_BACKLOG_REPLAY, DEFAULT_BACKLOG_REPLAY
            ),
        },
        # Bounds the aggregate history-replay write rate of this car.
        "replay": core.ReplayThrottle(
            entry.options.get(CONF_REPLAY_RATE, DEFAULT_REPLAY_RATE)
        ),
        # Cache of the last (seen, disabled) signature so the registry-backed
        # availability sync is skipped when nothing changed.
        "_avail_cache": None,
        # Per-channel last_seen (delta snapshots #91): only channels that sent
        # changes refresh their entry; exposed by the diagnostics sensor.
        "channel_last_seen": {},
        # Debounced dispatch state (see _schedule_data_dispatch).
        "_dispatch_scheduled": False,
        "_dispatch_cancel": None,
        # Device descriptor from the payload's top-level `dev` block. Absent
        # (car) payloads leave the last known phone descriptor intact so the
        # phone device's identity stays stable across car payloads.
        "device_class": core.DEVICE_CLASS_CAR,
        "device_id": None,
        "device_name": None,
        "device_manufacturer": None,
        "device_model": None,
    }

    # Register REST API endpoints once globally
    await _install_card(hass)
    global _VIEW_REGISTERED
    if not _VIEW_REGISTERED:
        hass.http.register_view(VehicleDataView)
        hass.http.register_view(VehicleCommandsView)
        hass.http.register_view(VehicleInfoView)
        hass.http.register_view(VehicleBearingView)
        # Deprecated: kept for pre-3.0 APKs; remove after transition period.
        hass.http.register_view(VehicleDataLegacyView)
        hass.http.register_view(VehicleCommandsLegacyView)
        _VIEW_REGISTERED = True

    # Register developer info service
    async def handle_developer_info(call):
        info_lines = []
        total_signals = 0
        for entry_id, store in hass.data.get(DOMAIN, {}).items():
            # Skip internal keys (e.g. "_view_registered", "_rate_limits") —
            # only per-vehicle stores carry a "data" dict.
            if entry_id.startswith("_"):
                continue
            signals = store.get("data", {}).get("signals", {})
            total_signals += len(signals)
            info_lines.append(
                f"<b>{html.escape(str(store.get('car_name', 'unknown')))}</b><br>"
                f"VVIN: {html.escape(str(store.get('vvn', '—')))} | FW: {html.escape(str(store.get('firmware', '—')))}<br>"
                f"Last seen: {html.escape(str(store.get('last_seen', '—')))} | Signals: {len(signals)}"
            )
        message = "<br><br>".join(info_lines) if info_lines else "No vehicles registered."
        async_create(
            hass,
            message,
            title="CARTelemetry Developer Info",
            notification_id=f"{DOMAIN}_developer_info",
        )

    if not hass.services.has_service(DOMAIN, SERVICE_DEVELOPER_INFO):
        hass.services.async_register(
            DOMAIN, SERVICE_DEVELOPER_INFO, handle_developer_info,
            schema=vol.Schema({})
        )

    # Register send_command service
    async def handle_send_command(call: ServiceCall):
        car_name = call.data.get("car_name")
        command = call.data.get("command")
        params = call.data.get("params")
        cmd_id = await async_enqueue_command(hass, car_name, command, params)
        return {"command_id": cmd_id}

    if not hass.services.has_service(DOMAIN, SERVICE_SEND_COMMAND):
        hass.services.async_register(
            DOMAIN, SERVICE_SEND_COMMAND, handle_send_command,
            schema=_COMMAND_SCHEMA
        )

    # Forward setup to platforms
    await hass.config_entries.async_forward_entry_setups(entry, PLATFORMS)

    # Anonymous daily heartbeat so the site can count unique HA installs.
    entry_id = entry.entry_id

    async def _daily_ping(_now=None) -> None:
        await _heartbeat_ping(hass, entry_id)

    hass.async_create_task(_daily_ping())
    entry.async_on_unload(
        async_track_time_interval(hass, _daily_ping, timedelta(hours=24))
    )

    return True


async def async_unload_entry(hass: HomeAssistant, entry):
    """Unload a config entry."""
    await hass.config_entries.async_unload_platforms(entry, PLATFORMS)

    if DOMAIN in hass.data and entry.entry_id in hass.data[DOMAIN]:
        store = hass.data[DOMAIN].pop(entry.entry_id)
        # Cancel a pending debounced dispatch so it cannot fire after unload.
        cancel = store.get("_dispatch_cancel") if isinstance(store, dict) else None
        if cancel is not None:
            cancel()
        rate_limits = hass.data[DOMAIN].get("_rate_limits")
        if isinstance(rate_limits, dict):
            core.drop_rate_limit(rate_limits, entry.entry_id)

    # Only remove shared resources when no entries remain.
    # _VIEW_REGISTERED is intentionally kept; HA has no public API to unregister
    # a view, and setting it to False here would cause a duplicate registration
    # error if the user adds the integration again without restarting HA.
    if hass.data.get(DOMAIN) and all(k.startswith("_") for k in hass.data[DOMAIN]):
        hass.services.async_remove(DOMAIN, SERVICE_DEVELOPER_INFO)
        hass.services.async_remove(DOMAIN, SERVICE_SEND_COMMAND)
        hass.data.pop(DOMAIN, None)
    return True


def _read_www_text(name: str) -> str:
    """Read a bundled www asset off the event loop."""
    return (Path(__file__).parent / "www" / name).read_text(encoding="utf-8")


class VehicleBearingView(HomeAssistantView):
    """Local, token-free image used by the standard entity badge."""

    url = "/api/cartelemetry/bearing/{entry_id}.svg"
    name = "api:cartelemetry:bearing"
    requires_auth = False

    async def get(self, request, entry_id):
        hass = request.app["hass"]
        store = hass.data.get(DOMAIN, {}).get(entry_id)
        if not isinstance(store, dict):
            return web.Response(status=404)
        data = store.get("data") or {}
        car_name = store.get("car_name", "")
        image = core.vehicle_image_name(car_name)
        source = await hass.async_add_executor_job(_read_www_text, image)
        attributes = (
            core.vehicle_visual_attributes(
                data, now=time.time(), last_seen=store.get("signal_last_seen") or {}
            )
            if image == "byd-song-pro-native.svg" else None
        )
        rotation = bearing_rotation_for_request(
            core.bearing_rotation(data), request.query.get("fixed")
        )
        if rotation is None:
            # After an HA restart the store is empty; keep the last rotation
            # from the entity picture URL (no coordinates are involved).
            raw = request.query.get("v", "")
            head = raw.split("-", 1)[0]
            if head.isdigit():
                rotation = int(head) % 360
        center = (195, 255) if image == "byd-song-pro-native.svg" else (64, 64)
        visual = core.vehicle_visual_version(attributes or {})
        etag = f'"{INTEGRATION_VERSION}-{rotation}-{visual}"'
        headers = {"ETag": etag, "Cache-Control": "no-cache"}
        if request.headers.get("If-None-Match") == etag:
            return web.Response(status=304, headers=headers)
        return web.Response(
            text=render_bearing_svg(source, rotation, attributes, center),
            content_type="image/svg+xml",
            headers=headers,
        )


class VehicleDataView(HomeAssistantView):
    """REST API endpoint to receive vehicle telemetry from the Android app."""

    url = "/api/cartelemetry"
    name = "api:cartelemetry"
    requires_auth = True

    async def post(self, request):
        """Handle POST request with vehicle data batch."""
        hass = request.app["hass"]
        try:
            return await self._handle_post(hass, request)
        except Exception as err:  # noqa: BLE001
            # Catch-all so any unexpected failure returns a JSON error and its
            # traceback lands in the HA log instead of aiohttp's opaque 500 page.
            _LOGGER.exception("api:cartelemetry unhandled error")
            return self.json(
                {"status": "error", "message": f"{type(err).__name__}: {err}"},
                status_code=500,
            )

    async def _handle_post(self, hass, request):
        try:
            # Read the raw body first, then parse + validate off the event loop
            # so a 1000-snapshot batch cannot stall Home Assistant.
            body = await request.read()
            data = await hass.async_add_executor_job(_parse_payload, body)
        except vol.Invalid as err:
            return self.json(
                {"status": "error", "message": f"invalid payload: {err}"},
                status_code=400,
            )
        except ValueError:
            return self.json(
                {"status": "error", "message": "invalid json"},
                status_code=400,
            )

        car_name = data["car_name"]
        vvn = data["vvn"]
        firmware = data["firmware"]
        app_version = data["app_version"]
        batch = data["batch"]
        _LOGGER.debug("api:cartelemetry POST car_name=%s batch=%d", car_name, len(batch))

        if DOMAIN not in hass.data:
            _LOGGER.warning("api:cartelemetry: integration not loaded (DOMAIN missing)")
            return self.json(
                {"status": "error", "message": "integration not loaded"},
                status_code=500,
            )

        entry_id = self._resolve_entry_id(hass, car_name)
        _LOGGER.debug("api:cartelemetry entry_id for %s -> %s", car_name, entry_id)
        if entry_id is None:
            return self.json(
                {"status": "error", "message": f"unknown car_name: {car_name}"},
                status_code=404,
            )

        try:
            return await self._process_batch(hass, entry_id, car_name, vvn,
                                             firmware, app_version, batch,
                                             data.get("ts"), data.get("dev"))
        except Exception as err:  # noqa: BLE001
            _LOGGER.exception("api:cartelemetry failed (car_name=%s)", car_name)
            return self.json(
                {"status": "error", "message": f"{type(err).__name__}: {err}"},
                status_code=500,
            )

    async def _process_batch(self, hass, entry_id, car_name, vvn,
                             firmware, app_version, batch, ts, dev=None):
        buckets = hass.data[DOMAIN].setdefault("_rate_limits", {})
        if not core.check_rate_limit(
            buckets, entry_id, dt_util.utcnow().timestamp(),
            RATE_LIMIT_WINDOW_SECONDS, RATE_LIMIT_MAX_REQUESTS,
        ):
            return self.json(
                {"status": "error", "message": "rate limit exceeded"},
                status_code=429,
            )

        store = hass.data[DOMAIN][entry_id]
        store["car_name"] = car_name
        store["vvn"] = vvn
        store["firmware"] = firmware
        store["app_version"] = app_version

        # Device descriptor (`dev`) selects the target device for this batch.
        # A missing block means the car device (backward compatible); a phone
        # descriptor is remembered so the phone device keeps its identity even
        # when car payloads arrive afterwards.
        device = core.parse_device(dev)
        store["device_class"] = device["class"]
        if device["class"] == core.DEVICE_CLASS_PHONE:
            for field in ("id", "name", "manufacturer", "model"):
                if device[field]:
                    store[f"device_{field}"] = device[field]

        # Validate snapshot shapes, then aggregate all snapshots in the batch,
        # keeping the latest value per signal and the most recent valid GPS
        # position. Sorting is chronological so later snapshots override
        # earlier ones regardless of batch order.
        if len(batch) >= 200:
            _LOGGER.warning("Large telemetry batch (%d snapshots) for %s", len(batch), car_name)

        # The aggregation is CPU-heavy; run it off the event loop so a large
        # offline batch cannot stall Home Assistant.
        def _compute():
            sb = core.validate_batch(batch)
            agg = core.aggregate_batch(sb)
            latest = agg["latest_signals"]
            if app_version:
                latest["app_version"] = app_version
            routed = core.route_device_signals(sb, latest, device["class"])
            return sb, agg, routed, core.build_gps_track(sb)

        try:
            sorted_batch, agg, routed, gps_track = await hass.async_add_executor_job(_compute)
        except BatchValidationError as err:
            return self.json(
                {"status": "error", "message": str(err)},
                status_code=400,
            )
        latest_signals = agg["latest_signals"]

        # Drop an out-of-order/replayed batch: if its newest snapshot is older
        # than the state already applied, it must not regress live values.
        prev_ts = store.get("data", {}).get("timestamp") if store.get("data") else None
        agg_ts = agg.get("timestamp")
        if prev_ts is not None and agg_ts is not None:
            try:
                if float(agg_ts) < float(prev_ts):
                    _LOGGER.debug("Dropping out-of-order batch (%s < %s)", agg_ts, prev_ts)
                    return self.json({"status": "ok", "dropped": "out_of_order"})
            except (TypeError, ValueError):
                pass

        # A batch without a GPS fix must not erase the last known map point.
        agg = core.preserve_last_gps(store.get("data") or {}, agg)

        # Variant 1 sensor availability: remember every signal ever received so
        # its sensor can be enabled once and never lost; unseen ones stay under
        # the HA "disabled" spoiler (entity_registry_enabled_default=False).
        old_seen = set(store["data"].get("seen_signals", set())) if store.get("data") else set()
        applied = {**routed["signals"], **routed["phone_signals"]}
        # Bounded to keys the integration can surface (registry-backed); unknown
        # keys are ignored here so the set cannot grow without limit.
        seen = (old_seen | set(applied.keys())) & _KNOWN_SIGNAL_KEYS
        disabled = set(agg.get("disabled_signals") or set())

        # Delta snapshots (#91): the app may send only changed signals. Merge them
        # into the previous full state instead of replacing it; only the channels
        # that produced changes refresh their per-channel last_seen.
        any_delta = False
        changed_channels: dict = {}
        for snap in sorted_batch:
            is_delta, chans = core.extract_delta(snap)
            if is_delta:
                any_delta = True
                for channel, keys in chans.items():
                    changed_channels.setdefault(channel, []).extend(keys)
        if any_delta:
            prev_data = store.get("data") or {}
            routed = {
                **routed,
                "signals": core.merge_signals(
                    prev_data.get("signals", {}), routed["signals"]
                ),
                "phone_signals": core.merge_signals(
                    prev_data.get("phone_signals", {}), routed["phone_signals"]
                ),
            }

        bearing_ts = None
        try:
            samples = (routed.get("signal_index") or {}).get("location_bearing") or ()
            if samples:
                bearing_ts = samples[-1][0]
        except (IndexError, KeyError, TypeError):
            bearing_ts = None
        previous_data = store.get("data") or {}
        if bearing_ts is None:
            bearing_ts = previous_data.get("bearing_timestamp")
        previous_signals = previous_data.get("signals") or {}
        if ("location_bearing" not in routed["signals"]
                and "location_bearing" in previous_signals):
            routed["signals"]["location_bearing"] = previous_signals["location_bearing"]

        received_at = time.time()
        store["signal_last_seen"] = core.update_signal_last_seen(
            store.get("signal_last_seen"), routed.get("signal_index"), received_at
        )

        store["data"] = {
            "timestamp": agg["timestamp"],
            "ts": ts if ts is not None else agg["timestamp"],
            "latitude": agg["latitude"],
            "longitude": agg["longitude"],
            "accuracy": agg["accuracy"],
            "fix_timestamp": agg["fix_timestamp"],
            "bearing_timestamp": bearing_ts,
            # Car-scoped maps read by car entities: no phone_* keys ever.
            "signals": routed["signals"],
            "signal_index": routed["signal_index"],
            # Phone-scoped maps read by phone entities; populated only in phone
            # mode (a phone_* key in a car payload is ignored entirely).
            "phone_signals": routed["phone_signals"],
            "phone_signal_index": routed["phone_signal_index"],
            "seen_signals": seen,
            "disabled_signals": disabled,
            # Full chronological batch so platforms can replay intermediate
            # values / GPS points instead of only the final aggregated state.
            "batch": sorted_batch,
            # Pre-grouped per-signal values / GPS points: entities do O(1)
            # lookups instead of scanning the whole batch.
            "gps_track": gps_track,
        }
        store["last_seen"] = dt_util.utcnow().isoformat()
        if changed_channels:
            store["channel_last_seen"] = core.update_channel_last_seen(
                store.get("channel_last_seen", {}), changed_channels, store["last_seen"]
            )

        _schedule_data_dispatch(hass, entry_id)
        newly = set(latest_signals.keys()) - old_seen
        if newly:
            await _async_enable_sensors(hass, entry_id, newly)
        avail_sig = core.availability_signature(seen, disabled)
        if avail_sig != store.get("_avail_cache"):
            store["_avail_cache"] = avail_sig
            await _async_sync_entity_availability(hass, entry_id, seen, disabled)

        return self.json({
            "status": "ok",
            "car_name": car_name,
            "snapshots": len(batch),
            "signals": len(latest_signals),
        })

    def _resolve_entry_id(self, hass: HomeAssistant, car_name: str):
        """Find config entry id by car_name."""
        for entry_id, store in hass.data.get(DOMAIN, {}).items():
            if not isinstance(entry_id, str) or entry_id.startswith("_"):
                continue
            if isinstance(store, dict) and store.get("car_name") == car_name:
                return entry_id
        return None


async def _async_sync_entity_availability(
    hass: HomeAssistant, entry_id: str, seen: set[str], disabled: set[str]
) -> None:
    """Deactivate entities for disabled signals and their dependent commands.

    Disabled signals (user unchecked them in the app) are deactivated in HA so
    they move under the "disabled" spoiler; dependent command entities are
    deactivated too. A user's own disable choice is always respected.
    """
    from .const import COMMAND_DEPENDS_ON

    reg = entity_registry.async_get(hass)

    def _set_disabled(unique: str, platforms: list) -> None:
        for pl in platforms:
            eid = reg.async_get_entity_id(pl, DOMAIN, unique)
            if eid is None:
                continue
            entry = reg.async_get(eid)
            if entry is None or entry.disabled_by == RegistryEntryDisabler.USER:
                continue
            reg.async_update_entity(eid, disabled_by=RegistryEntryDisabler.INTEGRATION)

    def _set_enabled(unique: str, platforms: list) -> None:
        for pl in platforms:
            eid = reg.async_get_entity_id(pl, DOMAIN, unique)
            if eid is None:
                continue
            entry = reg.async_get(eid)
            if entry is None or entry.disabled_by != RegistryEntryDisabler.INTEGRATION:
                continue
            reg.async_update_entity(eid, disabled_by=None)

    sensor_platforms = [Platform.SENSOR, Platform.BINARY_SENSOR]
    command_platforms = [Platform.SWITCH, Platform.BUTTON, Platform.NUMBER]

    # Sensors: deactivate disabled ones, re-enable enabled-and-seen ones.
    for key in seen:
        unique = f"{entry_id}_{key}"
        if key in disabled:
            _set_disabled(unique, sensor_platforms)
        else:
            _set_enabled(unique, sensor_platforms)

    # Commands that depend on a deactivated sensor follow it.
    def _command_targets(cmd_key: str) -> list[tuple[str, Platform]]:
        out = [(f"{entry_id}_{pl}_{cmd_key}", pl) for pl in command_platforms]
        if cmd_key == "doors_lock":
            out.append((f"{entry_id}_doors_lock", Platform.LOCK))
        return out

    for cmd_key, sensor_key in COMMAND_DEPENDS_ON.items():
        if sensor_key in disabled:
            for unique, pl in _command_targets(cmd_key):
                _set_disabled(unique, [pl])
        elif sensor_key in seen:
            for unique, pl in _command_targets(cmd_key):
                _set_enabled(unique, [pl])


async def _async_enable_sensors(hass: HomeAssistant, entry_id: str, signal_keys: set[str]) -> None:
    """Enable newly-seen sensor entities (Variant 1 availability).

    Sensors are created disabled-by-default (entity_registry_enabled_default=False),
    so unseen signals stay under the HA "disabled" spoiler. As soon as a signal is
    received the integration enables its entity; a user-disabled entity is kept off.
    """
    reg = entity_registry.async_get(hass)
    for key in signal_keys:
        unique = f"{entry_id}_{key}"
        entity_id = reg.async_get_entity_id(Platform.SENSOR, DOMAIN, unique)
        if entity_id is None:
            entity_id = reg.async_get_entity_id(Platform.BINARY_SENSOR, DOMAIN, unique)
        if entity_id is None:
            continue
        entry = reg.async_get(entity_id)
        if entry is None or entry.disabled_by != RegistryEntryDisabler.INTEGRATION:
            continue
        reg.async_update_entity(entity_id, disabled_by=None)


class VehicleCommandsView(HomeAssistantView):
    """REST API endpoint for the Android app to poll and acknowledge commands."""

    url = "/api/cartelemetry/commands"
    name = "api:cartelemetry_commands"
    requires_auth = True

    async def get(self, request):
        """Return pending commands for a given car_name and mark them delivered."""
        hass = request.app["hass"]
        car_name = request.query.get("car_name")

        if not car_name:
            return self.json(
                {"status": "error", "message": "missing car_name"},
                status_code=400,
            )

        entry_id = self._resolve_entry_id(hass, car_name)
        if entry_id is None:
            return self.json(
                {"status": "error", "message": f"unknown car_name: {car_name}"},
                status_code=404,
            )

        store = hass.data[DOMAIN][entry_id]
        commands = store.setdefault("commands", [])
        pending = []
        now = dt_util.utcnow()
        now_iso = now.isoformat()
        # Drop commands that were already acknowledged or that have not been
        # processed by the Android app within the timeout window (1 minute after
        # delivery or creation). This prevents the queue from filling up with
        # stale commands when the app is offline or fails to acknowledge.
        expired = [cmd for cmd in commands if core.is_command_expired(cmd, now)]
        if expired:
            _LOGGER.warning(
                "Expiring %s unacknowledged command(s) for %s", len(expired), car_name
            )
        commands[:] = [
            cmd for cmd in commands
            if not core.is_command_expired(cmd, now)
        ]
        for cmd in commands:
            if not cmd.get("delivered"):
                cmd["delivered"] = True
                cmd["delivered_at"] = now_iso
                pending.append(cmd)

        return self.json({
            "status": "ok",
            "car_name": car_name,
            "commands": pending,
        })

    async def post(self, request):
        """Acknowledge command execution result from the Android app."""
        hass = request.app["hass"]

        try:
            raw = await request.json()
            data = _ACK_SCHEMA(raw)
        except vol.Invalid as err:
            return self.json(
                {"status": "error", "message": f"invalid payload: {err}"},
                status_code=400,
            )
        except ValueError:
            return self.json(
                {"status": "error", "message": "invalid json"},
                status_code=400,
            )

        command_id = data["command_id"]
        status = data.get("status", "ok")
        message = data.get("message", "")

        updated = False
        for store in hass.data.get(DOMAIN, {}).values():
            if isinstance(store, dict) and "commands" in store:
                commands = store["commands"]
                for i, cmd in enumerate(commands):
                    if cmd.get("id") == command_id:
                        cmd["status"] = status
                        cmd["message"] = message
                        cmd["ack_at"] = dt_util.utcnow().isoformat()
                        updated = True
                        # Remove the command from the queue once acknowledged to
                        # prevent unbounded growth of the buffer.
                        commands.pop(i)
                        break
                if updated:
                    break

        if not updated:
            return self.json(
                {"status": "error", "message": f"unknown command_id: {command_id}"},
                status_code=404,
            )

        _LOGGER.info("Command %s acknowledged: %s (%s)", command_id, status, message)
        return self.json({
            "status": "ok",
            "command_id": command_id,
        })

    def _resolve_entry_id(self, hass: HomeAssistant, car_name: str):
        """Find config entry id by car_name."""
        for entry_id, store in hass.data.get(DOMAIN, {}).items():
            if not isinstance(entry_id, str) or entry_id.startswith("_"):
                continue
            if isinstance(store, dict) and store.get("car_name") == car_name:
                return entry_id
        return None


# Deprecated: legacy paths for APKs older than 3.0; remove after transition.
class VehicleDataLegacyView(VehicleDataView):
    url = "/api/byd_diplus"
    name = "api:byd_diplus_legacy"


class VehicleCommandsLegacyView(VehicleCommandsView):
    url = "/api/byd_diplus/commands"
    name = "api:byd_diplus_legacy_commands"


class VehicleInfoView(HomeAssistantView):
    """Reports integration/API version so the app can check compatibility."""

    url = "/api/cartelemetry/info"
    name = "api:cartelemetry_info"
    requires_auth = True

    async def get(self, request):
        """Return version + capabilities for the Android app."""
        hass = request.app["hass"]
        loaded = DOMAIN in hass.data and any(
            not str(key).startswith("_") for key in hass.data.get(DOMAIN, {})
        )
        return self.json({
            "status": "ok",
            "integration_version": INTEGRATION_VERSION,
            "api_version": API_VERSION,
            "loaded": loaded,
            "capabilities": {"batch": True, "commands": True},
        })


_STATIC_REGISTERED = False


def _copy_card_assets(hass) -> bool:
    """Copy the bundled card assets into www/community (blocking I/O → executor)."""
    global _STATIC_REGISTERED
    if _STATIC_REGISTERED:
        return True
    _STATIC_REGISTERED = True
    src = Path(__file__).parent / "www"
    try:
        dst = Path(hass.config.path("www")) / "community" / "cartelemetry-card"
        dst.mkdir(parents=True, exist_ok=True)
        for f in src.iterdir():
            if f.is_file() and not f.name.endswith("-preview.html"):
                shutil.copy2(f, dst / f.name)
        icons_src = src / "icons"
        if icons_src.is_dir():
            (dst / "icons").mkdir(parents=True, exist_ok=True)
            for icon in icons_src.glob("*.svg"):
                shutil.copy2(icon, dst / "icons" / icon.name)
        assets_src = src / "assets"
        if assets_src.is_dir():
            (dst / "assets").mkdir(parents=True, exist_ok=True)
            for asset in assets_src.iterdir():
                if asset.is_file():
                    shutil.copy2(asset, dst / "assets" / asset.name)
        replay_src = src / "cartelemetry-replay"
        if replay_src.is_dir():
            (dst / "cartelemetry-replay").mkdir(parents=True, exist_ok=True)
            drawing = replay_src / "byd-song-pro.svg"
            if drawing.is_file():
                shutil.copy2(drawing, dst / "cartelemetry-replay" / drawing.name)
        return True
    except Exception as err:  # noqa: BLE001 - fall back to the legacy static path
        _LOGGER.warning("www/community copy failed (%s) — falling back to /cartelemetry", err)
        return False


async def _register_card_resources(hass):
    """Register versioned lovelace resource modules (event-loop safe)."""
    base = "/local/community/cartelemetry-card"
    wanted = {
        "car-card.js": f"{base}/car-card.js?v={INTEGRATION_VERSION}",
        "vehicle-card.js": f"{base}/vehicle-card.js?v={INTEGRATION_VERSION}",
        "history-card.js": f"{base}/history-card.js?v={INTEGRATION_VERSION}",
    }
    try:
        lovelace = hass.data.get("lovelace")
        resources = getattr(lovelace, "resources", None)
        if resources is None and isinstance(lovelace, dict):
            resources = lovelace.get("resources")
        if resources is not None:
            # ResourceStorageCollection.async_items() returns [] until loaded.
            try:
                if hasattr(resources, "async_get_info"):
                    await resources.async_get_info()
                elif hasattr(resources, "async_load"):
                    await resources.async_load()
            except Exception as err:  # noqa: BLE001
                _LOGGER.debug("lovelace resource load: %s", err)
            items = resources.async_items() or []
            present = set()
            for item in items:
                old = getattr(item, "url", None) or item.get("url")
                if not old:
                    continue
                target = target_url(old, base, INTEGRATION_VERSION)
                if target is None:
                    present.add(old)
                    continue
                if old == target:
                    present.add(target)
                    continue
                item_id = getattr(item, "id", None)
                if item_id is None and isinstance(item, dict):
                    item_id = item.get("id")
                updated = False
                if item_id is not None:
                    try:
                        await resources.async_update_item(item_id, {"url": target})
                        updated = True
                    except Exception as err:  # noqa: BLE001 - older HA has no update
                        _LOGGER.debug("lovelace resource update %s: %s", old, err)
                if not updated:
                    if item_id is not None:
                        try:
                            await resources.async_delete_item(item_id)
                        except Exception as err:  # noqa: BLE001
                            _LOGGER.warning("lovelace resource delete %s: %s", old, err)
                    await resources.async_create_item(
                        {"res_type": "module", "url": target}
                    )
                present.add(target)
            for name, url in wanted.items():
                if url not in present:
                    await resources.async_create_item(
                        {"res_type": "module", "url": url}
                    )
            _LOGGER.info(
                "CARTelemetry lovelace resources registered: %s",
                ", ".join(wanted.values()),
            )
    except Exception as err:  # noqa: BLE001
        _LOGGER.warning("lovelace resource registration failed: %s", err)


async def _install_card(hass):
    """Install card assets (in executor) and register lovelace resources (async)."""
    ok = await hass.async_add_executor_job(_copy_card_assets, hass)
    if not ok:
        try:
            hass.http.register_static_path(
                "/cartelemetry", str(Path(__file__).parent / "www"), cache_headers=False
            )
        except Exception as e2:  # noqa: BLE001
            _LOGGER.debug("static path fallback: %s", e2)
    await _register_card_resources(hass)
