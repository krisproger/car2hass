/**
 * CARTelemetry «История автомобиля» — read-only Recorder replay.
 *
 * type: custom:cartelemetry-history-card
 * car: bydsongpro
 * tracker: device_tracker.bydsongpro_location_2
 *
 * No service calls, no entity writes, no external map tiles. The only fetch is
 * the bundled replay SVG; history comes through hass.callWS with the user auth.
 */
const CARD_VERSION = (() => {
  try {
    return new URL(import.meta.url).searchParams.get("v") || "";
  } catch (e) {
    return "";
  }
})();

const MODEL_URL = new URL("./history-model.js", import.meta.url);
if (CARD_VERSION) MODEL_URL.searchParams.set("v", CARD_VERSION);
const model = await import(MODEL_URL.href);

let INSTANCE = 0;

const LABELS = {
  driver_door: "Дверь ПЛ",
  passenger_door: "Дверь ПП",
  rear_left_door: "Дверь ЗЛ",
  rear_right_door: "Дверь ЗП",
  window_fl: "Окно ПЛ",
  window_fr: "Окно ПП",
  window_rl: "Окно ЗЛ",
  window_rr: "Окно ЗП",
  low_beam: "Ближний свет",
  high_beam: "Дальний свет",
  sidelights: "Габариты",
  left_turn: "Левый поворотник",
  right_turn: "Правый поворотник",
  hazard: "Аварийка",
  brake_pedal: "Стоп-сигналы",
  engine_rpm: "Двигатель",
  engine_status: "Статус двигателя",
  speed: "Скорость",
  location_speed: "Скорость GPS",
};

const STATE_PARTS = [
  "driver_door", "passenger_door", "rear_left_door", "rear_right_door",
  "window_fl", "window_fr", "window_rl", "window_rr",
  "low_beam", "high_beam", "sidelights", "brake_pedal",
  "left_turn", "right_turn", "hazard", "engine_rpm", "speed",
];

const KIND_LABELS = {
  door: "Двери",
  window: "Окна",
  light: "Свет",
  turn: "Поворотники",
  brake: "Стопы",
  engine: "Двигатель",
  movement: "Движение",
  other: "Другое",
};

class HistoryCard extends HTMLElement {
  constructor() {
    super();
    this._instance = INSTANCE++;
    this._prefix = `cth-${this._instance}-`;
    this._generation = 0;
    this._filterKinds = new Set(Object.keys(KIND_LABELS));
    this._time = 0;
    this._rate = 20;
    this._playing = false;
    this._loading = false;
    this._loaded = false;
    this._timeline = null;
    this._route = null;
    this._sources = null;
    this._carSvg = null;
  }

  setConfig(config) {
    if (!config || (!config.car && !config.tracker)) {
      throw new Error("cartelemetry-history-card: 'car' or 'tracker' is required");
    }
    const existed = !!this._content;
    this._config = { ...config };
    if (config.start != null) this._startMs = parseConfigTime(config.start);
    if (config.end != null) this._endMs = parseConfigTime(config.end);
    this._loaded = false;
    this._timeline = null;
    this._route = null;
    this._carSvg = null;
    if (existed) this._renderShell();
    else this._ensureRoot();
    if (this._hass) this._load();
  }

  set hass(hass) {
    this._hass = hass;
    this._ensureRoot();
    if (this._config && !this._loaded && !this._loading) this._load();
  }

  connectedCallback() {
    this._ensureRoot();
  }

  _ensureRoot() {
    if (!this.shadowRoot) this.attachShadow({ mode: "open" });
    if (!this._content && this._config) this._renderShell();
  }

  disconnectedCallback() {
    this._generation++;
    this._pause();
  }

  _tz() {
    return (this._hass && this._hass.config && this._hass.config.time_zone)
      || Intl.DateTimeFormat().resolvedOptions().timeZone;
  }

  _brakeScale() {
    if (this._config && this._config.brake_scale != null) {
      const scale = Number(this._config.brake_scale);
      return Number.isFinite(scale) && scale > 0 ? scale : 1;
    }
    const eid = this._sources && this._sources.entities
      ? this._sources.entities.brake_pedal : null;
    const state = eid && this._hass && this._hass.states
      ? this._hass.states[eid] : null;
    const unit = state && state.attributes
      ? state.attributes.unit_of_measurement : null;
    return unit && /ratio|fraction|доля/i.test(String(unit)) ? 100 : 1;
  }

  _renderShell() {
    if (!this.shadowRoot || !this._config) return;
    this._pause();
    const tz = this._tz();
    if (!this._startMs) {
      this._endMs = Date.now();
      this._startMs = this._endMs - 60 * 60 * 1000;
      this._time = this._startMs;
    }
    this.shadowRoot.innerHTML = `
      <style>
        :host { display: block; container-type: inline-size; }
        ha-card { padding: 16px; }
        .header { display: flex; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
        .title { font-size: 18px; font-weight: 600; }
        .subtitle, .hint, .zone { color: var(--secondary-text-color, #888); font-size: 12px; }
        .period { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin-top: 12px; }
        .period label { display: flex; gap: 4px; align-items: center; font-size: 12px; }
        input, select, button { font: inherit; color: inherit; }
        select { background: var(--card-background-color, #1c1c1c);
          border: 1px solid var(--divider-color, #444); border-radius: 8px; padding: 5px 6px; }
        input[type="datetime-local"] { background: var(--card-background-color, #1c1c1c);
          border: 1px solid var(--divider-color, #444); border-radius: 8px; padding: 5px; }
        button { cursor: pointer; border: 1px solid var(--divider-color, #444);
          border-radius: 8px; background: var(--secondary-background-color, #263d58); padding: 6px 9px; }
        .status { color: var(--secondary-text-color, #888); font-size: 12px; }
        .layout { display: grid; grid-template-columns: 1.15fr 1fr; gap: 14px; margin-top: 14px; }
        section { background: var(--secondary-background-color, #182332);
          border: 1px solid var(--divider-color, #2b3c50); border-radius: 14px; padding: 12px; }
        h2 { margin: 0 0 8px; font-size: 15px; }
        .map-card { display: flex; flex-direction: column; }
        .map-stage { background: #0b1420; border-radius: 10px; padding: 6px;
          flex: 1; display: flex; align-items: center; }
        .map-canvas { position: relative; width: 100%; aspect-ratio: 360 / 460;
          overflow: hidden; border-radius: 8px;
          background: radial-gradient(ellipse at center, #284b83, #111f42 78%); }
        .map-canvas svg { position: absolute; inset: 0; width: 100%; height: 100%;
          display: block; }
        .tile-layer image { pointer-events: none; }
        .map-stage.map-schematic .tile-layer { display: none; }
        .map-stage.map-tiles .map-canvas { background: #0b1420; }
        .map-stage.map-tiles .grid-bg,
        .map-stage.map-tiles .north,
        .map-stage.map-tiles .scale { display: none; }
        .map-attribution { position: absolute; right: 3px; bottom: 2px; font-size: 9px;
          line-height: 1.2; color: #e8f0fa; background: rgba(0, 0, 0, .5);
          padding: 1px 4px; border-radius: 4px; pointer-events: none; }
        .route { fill: none; stroke: #5d778f; stroke-width: 3; stroke-dasharray: 4 5; }
        .progress { fill: none; stroke: #54deef; stroke-width: 4; stroke-linecap: round; }
        .stops circle { fill: #5d778f; }
        .stops circle.reached { fill: #54deef; }
        .marker { fill: #72edf9; stroke: #0c2338; }
        .scale line { stroke: #c6d9ef; stroke-width: 1.6; }
        .scale text { fill: #c6d9ef; font-size: 11px; }
        .map-note { color: var(--secondary-text-color, #888); font-size: 12px; margin-top: 6px; }
        .telemetry { color: var(--primary-text-color, #eee); font-size: 13px; margin-bottom: 6px; }
        .car-stage { min-height: 220px; display: grid; place-items: center; }
        .car-stage svg { display: block; width: 100%; height: auto; max-height: 430px; }
        .car-stage svg .signal-cycle { animation: none !important; }
        .car-stage[data-signal-dim] .signal-cycle { opacity: .24; }
        .car-stage[data-paused] .motion-lines path,
        .car-stage[data-paused] .exhaust-smoke circle { animation-play-state: paused; }
        .state-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 4px 10px;
          margin-top: 8px; font-size: 12px; }
        .state-row { display: flex; justify-content: space-between; gap: 8px;
          border-bottom: 1px solid var(--divider-color, #333); padding: 2px 0; }
        .state-row .value { color: var(--secondary-text-color, #b6c4d6); text-align: right; }
        .state-row .value.unknown { color: var(--warning-color, #ffb74d); }
        details.sources { margin-top: 8px; font-size: 12px; }
        .source-row { display: grid; grid-template-columns: 1fr 1fr auto; gap: 6px;
          padding: 2px 0; border-bottom: 1px solid var(--divider-color, #333); }
        .source-row .missing { color: var(--warning-color, #ffb74d); }
        .timeline { margin-top: 14px; }
        .controls { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
        .seek { width: 100%; margin: 10px 0; accent-color: #54deef; }
        .clock { font-variant-numeric: tabular-nums; color: #78ebf5; }
        .filters { display: flex; flex-wrap: wrap; gap: 6px; margin: 6px 0; }
        .filters button.active { background: #215e77; }
        .events { display: flex; flex-wrap: wrap; gap: 6px; max-height: 150px; overflow: auto; }
        .events button { font-size: 12px; }
        .empty { color: var(--warning-color, #ffb74d); padding: 8px 0; }
        .truncated { color: var(--warning-color, #ffb74d); font-size: 12px; margin-top: 6px; }
        @container (max-width: 720px) {
          .layout { grid-template-columns: 1fr; }
        }
      </style>
      <ha-card>
        <div class="header">
          <div>
            <div class="title">${escapeHtml(this._config.title || "История автомобиля")}</div>
            <div class="subtitle">${escapeHtml(this._config.car || this._config.tracker || "")}</div>
          </div>
          <div class="zone">Часовой пояс: ${escapeHtml(tz)}</div>
        </div>
        <div class="period">
          <label>С <input class="start" type="datetime-local"></label>
          <label>По <input class="end" type="datetime-local"></label>
          <button class="hour">Последний час</button>
          <button class="day">Последние сутки</button>
          <button class="apply">Показать</button>
          <span class="status"></span>
        </div>
        <div class="layout">
          <section class="map-card">
            <h2>Маршрут</h2>
            <div class="map-stage map-schematic">
              <div class="map-canvas">
              <svg viewBox="0 0 360 460" role="img" aria-label="Карта маршрута">
                <defs>
                  <pattern id="${this._prefix}grid" width="36" height="36"
                           patternUnits="userSpaceOnUse">
                    <path d="M36 0H0V36" fill="none" stroke="#283b51"/>
                  </pattern>
                </defs>
                <rect class="grid-bg" width="360" height="460"
                      fill="url(#${this._prefix}grid)"/>
                <g class="tile-layer" aria-hidden="true"></g>
                <text class="north" x="25" y="34" fill="#c6d9ef">↑ С</text>
                <path class="route"></path>
                <path class="progress"></path>
                <g class="stops"></g>
                <g class="scale" transform="translate(26 432)" visibility="hidden">
                  <line class="scale-left" x1="0" y1="-4" x2="0" y2="4"/>
                  <line class="scale-bar" x1="0" y1="0" x2="60" y2="0"/>
                  <line class="scale-right" x1="60" y1="-4" x2="60" y2="4"/>
                  <text class="scale-label" x="0" y="-9">—</text>
                </g>
                <g class="marker" visibility="hidden">
                  <circle r="12" fill="#0c2338" stroke="#72edf9"/>
                  <path d="M0 -8 6 6 0 3 -6 6Z" fill="#72edf9"/>
                </g>
              </svg>
              <div class="map-attribution" hidden>© OpenStreetMap</div>
              </div>
            </div>
            <div class="map-note"></div>
          </section>
          <section class="car-card">
            <h2>Состояние автомобиля</h2>
            <div class="telemetry"></div>
            <div class="car-stage"></div>
            <div class="state-grid"></div>
            <div class="truncated" hidden>История обрезана</div>
            <details class="sources">
              <summary>Источники</summary>
              <div class="source-rows"></div>
            </details>
          </section>
        </div>
        <section class="timeline">
          <div class="controls">
            <button class="restart">В начало</button>
            <button class="play">Пуск</button>
            <label>Темп <select class="rate">
              <option value="1">1</option><option value="5">5</option>
              <option value="20" selected>20</option><option value="60">60</option>
            </select> ×</label>
            <output class="clock"></output>
          </div>
          <input class="seek" type="range" min="0" max="1" step="1000" value="0">
          <div class="filters"></div>
          <div class="events"></div>
        </section>
      </ha-card>`;

    this._startInput = this.shadowRoot.querySelector(".start");
    this._endInput = this.shadowRoot.querySelector(".end");
    this._status = this.shadowRoot.querySelector(".status");
    this._mapRoute = this.shadowRoot.querySelector(".map-stage .route");
    this._mapProgress = this.shadowRoot.querySelector(".map-stage .progress");
    this._mapStops = this.shadowRoot.querySelector(".map-stage .stops");
    this._scale = this.shadowRoot.querySelector(".map-stage .scale");
    this._scaleBar = this.shadowRoot.querySelector(".map-stage .scale-bar");
    this._scaleRight = this.shadowRoot.querySelector(".map-stage .scale-right");
    this._scaleLabel = this.shadowRoot.querySelector(".map-stage .scale-label");
    this._marker = this.shadowRoot.querySelector(".map-stage .marker");
    this._mapNote = this.shadowRoot.querySelector(".map-note");
    this._mapStage = this.shadowRoot.querySelector(".map-stage");
    this._mapSvg = this.shadowRoot.querySelector(".map-stage svg");
    this._tileLayer = this.shadowRoot.querySelector(".tile-layer");
    this._attribution = this.shadowRoot.querySelector(".map-attribution");
    this._telemetry = this.shadowRoot.querySelector(".telemetry");
    this._carStage = this.shadowRoot.querySelector(".car-stage");
    this._stateGrid = this.shadowRoot.querySelector(".state-grid");
    this._sourceRows = this.shadowRoot.querySelector(".source-rows");
    this._truncated = this.shadowRoot.querySelector(".truncated");
    this._seek = this.shadowRoot.querySelector(".seek");
    this._clock = this.shadowRoot.querySelector(".clock");
    this._playButton = this.shadowRoot.querySelector(".play");
    this._rateSelect = this.shadowRoot.querySelector(".rate");
    this._filters = this.shadowRoot.querySelector(".filters");
    this._events = this.shadowRoot.querySelector(".events");
    this._content = this.shadowRoot.querySelector("ha-card");

    this._startInput.value = this._localInput(this._startMs);
    this._endInput.value = this._localInput(this._endMs);
    this._startInput.addEventListener("change", () => this._applyPeriod());
    this._endInput.addEventListener("change", () => this._applyPeriod());
    this.shadowRoot.querySelector(".apply").addEventListener("click", () => this._applyPeriod());
    this.shadowRoot.querySelector(".hour").addEventListener("click", () => {
      this._endMs = Date.now();
      this._startMs = this._endMs - 3600 * 1000;
      this._syncPeriodInputs();
      this._load();
    });
    this.shadowRoot.querySelector(".day").addEventListener("click", () => {
      this._endMs = Date.now();
      this._startMs = this._endMs - 24 * 3600 * 1000;
      this._syncPeriodInputs();
      this._load();
    });
    this._playButton.addEventListener("click", () => this._togglePlay());
    this.shadowRoot.querySelector(".restart").addEventListener("click", () => {
      this._pause();
      this._renderAt(this._startMs);
    });
    this._seek.addEventListener("input", () => {
      this._pause();
      this._renderAt(Number(this._seek.value));
    });
    this._rateSelect.addEventListener("change", () => {
      this._rate = Number(this._rateSelect.value) || 20;
    });
    this._mapSvg.addEventListener("click", (event) => this._mapClick(event));

    this._renderFilters();
    this._renderStateRows();
    if (this._sources) this._renderSources();
    if (this._timeline) this._renderTimeline();
    this._status.textContent = "Загрузка истории…";
  }

  _syncPeriodInputs() {
    if (!this._startInput) return;
    this._startInput.value = this._localInput(this._startMs);
    this._endInput.value = this._localInput(this._endMs);
  }

  _localInput(ms) {
    const parts = new Intl.DateTimeFormat("en-CA", {
      timeZone: this._tz(),
      year: "numeric", month: "2-digit", day: "2-digit",
      hour: "2-digit", minute: "2-digit", hour12: false,
    }).formatToParts(new Date(ms));
    const map = {};
    for (const part of parts) map[part.type] = part.value;
    return `${map.year}-${map.month}-${map.day}T${map.hour}:${map.minute}`;
  }

  _applyPeriod() {
    const start = model.toUtc(this._startInput.value, this._tz());
    const end = model.toUtc(this._endInput.value, this._tz());
    if (!Number.isFinite(start) || !Number.isFinite(end) || end <= start) {
      this._status.textContent = "Проверьте период";
      return;
    }
    this._startMs = start;
    this._endMs = end;
    this._load();
  }

  async _load() {
    if (!this._hass || !this._config) return;
    const gen = ++this._generation;
    this._loading = true;
    this._loaded = false;
    this._status.textContent = "Загрузка истории…";
    const sources = model.resolveSources(this._hass, this._config);
    this._sources = sources;
    if (!sources.tracker) {
      this._loading = false;
      this._loaded = true;
      this._status.textContent = "Трекер не найден";
      this._renderSources();
      this.dispatchEvent(new CustomEvent("ct-ready"));
      return;
    }
    try {
      const span = this._endMs - this._startMs;
      const chunkMs = span > 24 * 3600 * 1000 ? 6 * 3600 * 1000 : 3600 * 1000;
      const raw = await model.fetchHistory(
        this._hass, sources, this._startMs, this._endMs,
        {chunkMs, isCurrent: () => gen === this._generation}
      );
      if (gen !== this._generation || !raw || raw.stale) return;
      const timeline = model.normalizeHistory(raw, sources, this._startMs, {
        brakeOn: this._config.brake_on ?? 5,
        brakeOff: this._config.brake_off ?? 2,
        brakeScale: this._brakeScale(),
      });
      this._timeline = timeline;
      this._mapTiles = timeline.points.length
        ? await this._prepareTiles(gen) : false;
      if (gen !== this._generation) return;
      this._route = this._mapTiles
        ? model.buildMapView(timeline.points, this._mapOptions())
        : model.buildRoute(timeline.points, this._mapOptions());
      this._applyMapMode();
      await this._loadSvg();
      if (gen !== this._generation) return;
      this._time = this._startMs;
      this._renderBody();
      this._renderAt(this._startMs);
      this._loading = false;
      this._loaded = true;
      this._status.textContent = timeline.points.length || timeline.events.length
        ? "" : "Нет данных за период";
      this.dispatchEvent(new CustomEvent("ct-ready"));
    } catch (error) {
      if (gen !== this._generation) return;
      this._loading = false;
      this._loaded = true;
      this._status.textContent = "Ошибка истории: " + (error && error.message ? error.message : error);
      this.dispatchEvent(new CustomEvent("ct-ready"));
    }
  }

  async _loadSvg() {
    if (this._carSvg) return;
    const explicit = this._config.svg_url;
    const url = explicit
      ? new URL(explicit, document.baseURI)
      : new URL("./cartelemetry-replay/byd-song-pro.svg", import.meta.url);
    if (!url.search && CARD_VERSION) url.searchParams.set("v", CARD_VERSION);
    const response = await fetch(url.href);
    if (!response.ok) throw new Error("SVG " + response.status);
    const text = await response.text();
    const isolated = isolateSvg(text, this._prefix);
    this._carStage.innerHTML = isolated;
    this._carSvg = this._carStage.querySelector("svg");
    this._azimuth = this._carSvg
      ? this._carSvg.querySelector(`[id="${this._prefix}byd-azimuth"]`)
      : null;
  }

  _mapOptions() {
    return {
      gapSeconds: this._config.gap_seconds ?? 60,
      jumpMeters: this._config.jump_meters ?? 500,
      width: 360, height: 460, padding: 24,
    };
  }

  async _prepareTiles(gen) {
    const mode = this._config.map_mode || "auto";
    if (mode === "schematic") return false;
    const explicit = this._config.tile_url;
    this._tileBase = explicit
      || "/api/map_tiles/raster/{z}/{x}/{y}.png?token={token}";
    this._tileAttribution = this._config.tile_attribution || "© OpenStreetMap";
    this._tileFallback = false;
    if (explicit && !String(explicit).includes("{token}")) return true;
    try {
      const result = await this._hass.callWS({type: "map_tiles/access_token"});
      if (gen !== this._generation || !result || !result.token) return false;
      this._tileToken = result.token;
      return true;
    } catch (error) {
      return false;
    }
  }

  _applyMapMode() {
    if (!this._mapStage) return;
    this._mapStage.classList.toggle("map-tiles", Boolean(this._mapTiles));
    this._mapStage.classList.toggle("map-schematic", !this._mapTiles);
    if (this._attribution) {
      this._attribution.hidden = !this._mapTiles;
      if (this._mapTiles) {
        this._attribution.textContent = this._tileAttribution || "© OpenStreetMap";
      }
    }
  }

  _renderMap() {
    if (!this._mapRoute) return;
    this._mapRoute.setAttribute(
      "d", pathForSegments(this._route ? this._route.segments : [])
    );
    this._renderStops();
    this._renderScale();
    this._renderTiles();
  }

  _renderTiles() {
    if (!this._tileLayer) return;
    this._tileLayer.innerHTML = "";
    if (!this._mapTiles || !this._route || !this._route.tiles) return;
    for (const tile of this._route.tiles) {
      const image = document.createElementNS("http://www.w3.org/2000/svg", "image");
      image.setAttribute("href", model.tileUrl(this._tileBase, tile, this._tileToken));
      image.setAttribute("x", String(tile.left));
      image.setAttribute("y", String(tile.top));
      image.setAttribute("width", "256");
      image.setAttribute("height", "256");
      image.setAttribute("preserveAspectRatio", "none");
      image.addEventListener("error", () => this._fallbackToSchematic(), {once: true});
      this._tileLayer.append(image);
    }
  }

  _fallbackToSchematic() {
    if (!this._mapTiles || this._tileFallback) return;
    this._tileFallback = true;
    this._mapTiles = false;
    this._route = model.buildRoute(this._timeline.points, this._mapOptions());
    this._applyMapMode();
    this._renderMap();
    this._renderAt(this._time);
  }

  _renderBody() {
    this._renderMap();
    this._renderSources();
    this._renderStateRows();
    this._renderTimeline();
    this._truncated.hidden = !(this._timeline && this._timeline.truncated);
    if (this._timeline && !this._timeline.points.length && !this._timeline.events.length) {
      this._status.textContent = "Нет данных за период";
    }
  }

  _renderScale() {
    if (!this._scale || !this._scaleBar) return;
    if (this._mapTiles) {
      this._scale.setAttribute("visibility", "hidden");
      return;
    }
    const scale = this._route && this._route.bounds ? this._route.bounds.scale : null;
    if (!scale || !Number.isFinite(scale) || scale <= 0) {
      this._scale.setAttribute("visibility", "hidden");
      return;
    }
    const steps = [5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 20000];
    const wanted = 90 / scale;
    let meters = steps[0];
    for (const step of steps) {
      if (step <= wanted) meters = step;
    }
    const px = Math.max(6, meters * scale);
    const text = meters >= 1000 ? `${meters / 1000} км` : `${meters} м`;
    this._scaleBar.setAttribute("x2", px.toFixed(1));
    this._scaleRight.setAttribute("x1", px.toFixed(1));
    this._scaleRight.setAttribute("x2", px.toFixed(1));
    this._scaleLabel.textContent = text;
    this._scale.setAttribute("visibility", "visible");
  }

  _renderStops() {
    if (!this._mapStops) return;
    this._mapStops.innerHTML = "";
    this._stopDots = [];
    const segments = this._route ? this._route.segments : [];
    for (const segment of segments) {
      if (!segment || segment.length !== 1) continue;
      const circle = document.createElementNS("http://www.w3.org/2000/svg", "circle");
      const pixel = segment[0];
      circle.setAttribute("cx", pixel.x.toFixed(2));
      circle.setAttribute("cy", pixel.y.toFixed(2));
      circle.setAttribute("r", "3.5");
      circle.dataset.t = String(pixel.point.t);
      this._mapStops.append(circle);
      this._stopDots.push(circle);
    }
  }

  _renderSources() {
    if (!this._sourceRows || !this._sources) return;
    const rows = [];
    const add = (label, eid, uniqueId, status) => {
      rows.push(`<div class="source-row"><span>${escapeHtml(label)}</span>
        <span>${escapeHtml(eid || "—")}</span>
        <span class="${status === "ok" ? "" : "missing"}">${escapeHtml(status)}</span></div>`);
    };
    add("Трекер", this._sources.tracker, "", this._sources.tracker ? "ok" : "нет");
    for (const key of model.SIGNAL_KEYS) {
      const eid = this._sources.entities[key];
      const entry = eid && this._hass.entities ? this._hass.entities[eid] : null;
      const status = !eid ? "нет данных"
        : this._sources.disabled.includes(key) ? "отключено"
          : this._sources.missing.includes(key) ? "нет данных" : "ok";
      add(LABELS[key] || key, eid, entry ? entry.unique_id : "", status);
    }
    this._sourceRows.innerHTML = rows.join("");
  }

  _renderStateRows() {
    if (!this._stateGrid) return;
    this._stateValues = {};
    this._stateGrid.innerHTML = "";
    for (const key of STATE_PARTS) {
      const row = document.createElement("div");
      row.className = "state-row";
      const label = document.createElement("span");
      label.textContent = LABELS[key] || key;
      const value = document.createElement("span");
      value.className = "value";
      row.append(label, value);
      this._stateGrid.append(row);
      this._stateValues[key] = value;
    }
  }

  _renderFilters() {
    if (!this._filters) return;
    this._filters.innerHTML = "";
    for (const [kind, label] of Object.entries(KIND_LABELS)) {
      const button = document.createElement("button");
      button.textContent = label;
      button.classList.toggle("active", this._filterKinds.has(kind));
      button.addEventListener("click", () => {
        if (this._filterKinds.has(kind)) this._filterKinds.delete(kind);
        else this._filterKinds.add(kind);
        button.classList.toggle("active", this._filterKinds.has(kind));
        this._renderTimeline();
      });
      this._filters.append(button);
    }
  }

  _renderTimeline() {
    if (!this._timeline || !this._seek) return;
    this._seek.min = String(this._startMs);
    this._seek.max = String(this._endMs);
    this._seek.step = "1000";
    this._events.innerHTML = "";
    const groups = model.groupEvents(this._timeline.log || [])
      .map((group) => ({
        t: group.t,
        changes: group.changes.filter((change) => this._filterKinds.has(change.kind)),
      }))
      .filter((group) => group.changes.length);
    if (!groups.length) {
      const empty = document.createElement("div");
      empty.className = "empty";
      empty.textContent = "Нет событий за период";
      this._events.append(empty);
      return;
    }
    for (const group of groups) {
      const button = document.createElement("button");
      const details = group.changes.map((change) => this._changeText(change));
      button.textContent = `${this._formatTime(group.t)} · ${details.join("; ")}`;
      button.title = details.join("; ");
      button.addEventListener("click", () => {
        this._pause();
        this._renderAt(group.t);
      });
      this._events.append(button);
    }
  }

  _changeText(change) {
    const label = LABELS[change.key] || KIND_LABELS[change.kind] || change.key;
    if (change.kind === "movement") {
      return change.value === "start" ? "Начало движения" : "Конец движения";
    }
    if (change.kind === "engine") {
      return change.value === "on" ? "Двигатель запущен" : "Двигатель остановлен";
    }
    if (change.kind === "door" || change.kind === "window") {
      return `${label}: ${change.value === "open" ? "открыто" : "закрыто"}`;
    }
    if (change.kind === "brake") {
      return `Стоп-сигналы: ${change.value === "on" ? "включены" : "выключены"}`;
    }
    if (change.kind === "light" || change.kind === "turn") {
      return `${label}: ${change.value === "on" ? "вкл" : "выкл"}`;
    }
    return `${label}: ${change.value}`;
  }

  _renderAt(t) {
    if (!this._timeline || !this._route) return;
    this._time = Math.max(this._startMs, Math.min(this._endMs, Number(t) || 0));
    const at = model.stateAt(this._timeline, this._time);
    const marker = this._route.markerAt(this._time);
    const progress = pathForSegments(
      this._route.segments.map((segment) =>
        segment.filter((pixel) => pixel.point.t <= this._time))
    );
    this._mapProgress.setAttribute("d", progress);
    for (const dot of this._stopDots || []) {
      dot.classList.toggle("reached", Number(dot.dataset.t) <= this._time);
    }
    if (marker) {
      const rotation = marker.point.rotation == null ? 0 : marker.point.rotation;
      this._marker.setAttribute("visibility", "visible");
      this._marker.setAttribute(
        "transform", `translate(${marker.x} ${marker.y}) rotate(${rotation})`
      );
      this._mapNote.textContent = marker.stale
        ? "Устаревшие данные GPS" : "";
      this._telemetry.textContent = [
        marker.point.speed == null ? "—" : `${Math.round(marker.point.speed)} км/ч`,
        marker.point.rotation == null ? null : `курс ${Math.round(marker.point.rotation)}°`,
      ].filter(Boolean).join(" · ");
    } else {
      this._marker.setAttribute("visibility", "hidden");
      const hasFixes = this._timeline.points && this._timeline.points.length > 0;
      this._mapNote.textContent = hasFixes
        ? "Ожидание первой точки" : "Нет данных GPS за период";
      this._telemetry.textContent = "";
    }
    this._applyCar(at.values, marker);
    this._updateStateValues(at);
    this._seek.value = String(this._time);
    this._clock.value = `${this._formatTime(this._time)} / ${this._formatTime(this._endMs)}`;
    this._carStage.toggleAttribute("data-paused", !this._playing);
  }

  _applyCar(values, marker) {
    if (!this._carSvg) return;
    const set = (key, value) => {
      if (this._carSvg.getAttribute(`data-${key}`) !== value) {
        this._carSvg.setAttribute(`data-${key}`, value);
      }
    };
    set("door-fl", values.driver_door || "unknown");
    set("door-fr", values.passenger_door || "unknown");
    set("door-rl", values.rear_left_door || "unknown");
    set("door-rr", values.rear_right_door || "unknown");
    set("window-fl", values.window_fl || "unknown");
    set("window-fr", values.window_fr || "unknown");
    set("window-rl", values.window_rl || "unknown");
    set("window-rr", values.window_rr || "unknown");
    const low = values.low_beam;
    const high = values.high_beam;
    const headlights = low === "on" || high === "on" ? "on"
      : low === "off" || high === "off" ? "off" : "unknown";
    set("headlights", headlights);
    set("tail-lights", values.sidelights || "unknown");
    set("brake-lights", values.brake_pedal || "unknown");
    const hazard = values.hazard === "on";
    set("turn-left", hazard ? "on" : (values.left_turn || "unknown"));
    set("turn-right", hazard ? "on" : (values.right_turn || "unknown"));
    const rpm = Number(values.engine_rpm);
    const status = String(values.engine_status || "").toLowerCase();
    const engine = (Number.isFinite(rpm) && rpm > 0)
      || ["on", "running", "started", "run", "1", "true", "engine running"].includes(status);
    set("engine-running", engine ? "on" : "off");
    const speed = [marker && marker.point.speed, values.speed, values.location_speed]
      .map((value) => Number(value))
      .find((value) => Number.isFinite(value));
    const fresh = !marker || !marker.stale;
    const moving = fresh && speed != null && speed > 3;
    set("moving", moving ? "on" : "off");
    if (moving) {
      this._carSvg.style.setProperty(
        "--byd-motion-duration", `${Math.max(0.25, 30 / speed)}s`
      );
    }
    if (this._azimuth) {
      const rotation = this._config.rotate_car && marker && marker.point.rotation != null
        ? marker.point.rotation : 0;
      this._azimuth.setAttribute("transform", `rotate(${rotation} 195 255)`);
    }
    this._carStage.toggleAttribute("data-signal-dim", model.phaseAt(this._time).dim);
  }

  _updateStateValues(at) {
    for (const key of STATE_PARTS) {
      const element = this._stateValues[key];
      if (!element) continue;
      let raw = at.values[key];
      if (key === "speed" && (raw == null || raw === "unknown")) {
        raw = at.values.location_speed;
      } else if (key === "engine_rpm" && (raw == null || raw === "unknown")) {
        const status = at.values.engine_status;
        if (status === "on" || status === "off") raw = status === "on" ? 1 : 0;
      }
      const value = this._stateText(key, raw, at.updatedAt[key]);
      element.textContent = value.text;
      element.classList.toggle("unknown", value.unknown);
      element.title = value.title;
    }
  }

  _stateText(key, value, updatedAt) {
    const stamp = updatedAt && updatedAt > 0
      ? ` · ${this._formatTime(updatedAt)}` : "";
    if (value == null || value === "unknown" || value === "unavailable") {
      return {text: "Нет данных", unknown: true, title: "Нет данных"};
    }
    if (["driver_door", "passenger_door", "rear_left_door", "rear_right_door"].includes(key)) {
      return {text: (value === "open" ? "Открыто" : "Закрыто") + stamp,
        unknown: false, title: `${LABELS[key]}: ${value}`};
    }
    if (key.startsWith("window_")) {
      return {text: (value === "open" ? "Открыто" : "Закрыто") + stamp,
        unknown: false, title: `${LABELS[key]}: ${value}`};
    }
    if (key === "brake_pedal") {
      return {text: (value === "on" ? "Включены" : "Выключены") + stamp,
        unknown: false, title: "По нажатию педали тормоза"};
    }
    if (key === "engine_rpm") {
      const rpm = Number(value);
      return {text: Number.isFinite(rpm) && rpm > 0 ? "Работает" : "Выключен",
        unknown: false, title: `${LABELS[key]}: ${value}`};
    }
    if (key === "speed") {
      const speed = Number(value);
      return {text: Number.isFinite(speed) ? `${Math.round(speed)} км/ч` : String(value),
        unknown: false, title: `${LABELS[key]}: ${value}`};
    }
    return {text: (value === "on" ? "Включено" : value === "off" ? "Выключено" : String(value)) + stamp,
      unknown: false, title: `${LABELS[key]}: ${value}`};
  }

  _formatTime(ms) {
    return model.formatInZone(ms, this._tz(), {
      year: undefined, month: undefined, day: undefined,
      hour: "2-digit", minute: "2-digit", second: "2-digit",
    });
  }

  seek(t) {
    this._pause();
    this._renderAt(t);
  }

  renderAt(t) {
    this._renderAt(t);
  }

  currentTime() {
    return this._time;
  }

  snapshot() {
    if (!this._carSvg) return null;
    const attrs = {};
    for (const attr of this._carSvg.attributes) {
      if (attr.name.startsWith("data-")) attrs[attr.name] = attr.value;
    }
    return {
      progress: this._mapProgress.getAttribute("d"),
      marker: this._marker.getAttribute("transform"),
      markerVisible: this._marker.getAttribute("visibility"),
      attrs,
      dim: this._carStage.hasAttribute("data-signal-dim"),
      clock: this._clock.value,
      state: this._stateGrid.textContent,
      log: this._events.textContent,
    };
  }

  _mapClick(event) {
    if (!this._route || !this._mapSvg) return;
    const ctm = this._mapSvg.getScreenCTM();
    if (!ctm) return;
    const point = this._mapSvg.createSVGPoint();
    point.x = event.clientX;
    point.y = event.clientY;
    const local = point.matrixTransform(ctm.inverse());
    const nearest = this._route.nearest(local.x, local.y);
    if (nearest) {
      this._pause();
      this._renderAt(nearest.point.t);
    }
  }

  _togglePlay() {
    if (this._playing) {
      this._pause();
      return;
    }
    if (this._time >= this._endMs) this._renderAt(this._startMs);
    this._playing = true;
    this._playButton.textContent = "Пауза";
    this._carStage.removeAttribute("data-paused");
    this._lastFrame = performance.now();
    this._raf = requestAnimationFrame((now) => this._frame(now));
  }

  _pause() {
    this._playing = false;
    if (this._playButton) this._playButton.textContent = "Пуск";
    if (this._raf) cancelAnimationFrame(this._raf);
    this._raf = null;
    if (this._carStage) this._carStage.setAttribute("data-paused", "");
  }

  _frame(now) {
    if (!this._playing) return;
    const delta = Math.max(0, now - this._lastFrame);
    this._lastFrame = now;
    const next = Math.min(this._endMs, this._time + delta * this._rate);
    this._renderAt(next);
    if (next >= this._endMs) {
      this._pause();
      return;
    }
    this._raf = requestAnimationFrame((at) => this._frame(at));
  }

  getCardSize() {
    return 12;
  }

  getGridOptions() {
    return { columns: 12, min_columns: 6 };
  }

  static getConfigElement() {
    return null;
  }

  static getStubConfig() {
    return {
      car: "bydsongpro",
      tracker: "device_tracker.bydsongpro_location_2",
    };
  }
}

function parseConfigTime(value) {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  const parsed = Date.parse(String(value));
  return Number.isFinite(parsed) ? parsed : null;
}

function pathForSegments(segments) {
  const parts = [];
  for (const segment of segments || []) {
    const points = segment || [];
    if (!points.length) continue;
    let path = "";
    for (let i = 0; i < points.length; i++) {
      const pixel = points[i];
      path += `${i === 0 ? "M" : "L"}${pixel.x.toFixed(2)} ${pixel.y.toFixed(2)}`;
    }
    parts.push(path);
  }
  return parts.join(" ");
}

function isolateSvg(text, prefix) {
  const doc = new DOMParser().parseFromString(text, "image/svg+xml");
  const svg = doc.documentElement;
  const ids = new Map();
  for (const element of svg.querySelectorAll("[id]")) {
    const id = element.getAttribute("id");
    ids.set(id, prefix + id);
    element.setAttribute("id", prefix + id);
  }
  const replaceRefs = (value) => {
    if (!value) return value;
    let out = value;
    for (const [oldId, newId] of ids) {
      out = out.split(`url(#${oldId})`).join(`url(#${newId})`);
      if (out === `#${oldId}`) out = `#${newId}`;
    }
    return out;
  };
  for (const element of svg.querySelectorAll("*")) {
    for (const attr of [...element.attributes]) {
      if (attr.name === "href" || attr.name.endsWith(":href")) {
        if (attr.value.startsWith("#")) {
          element.setAttribute(attr.name, replaceRefs(attr.value));
        }
      } else if (attr.value.includes("url(#")) {
        element.setAttribute(attr.name, replaceRefs(attr.value));
      }
    }
  }
  for (const element of svg.querySelectorAll("[aria-labelledby]")) {
    const labels = element.getAttribute("aria-labelledby").split(/\s+/);
    element.setAttribute(
      "aria-labelledby",
      labels.map((id) => ids.get(id) || id).join(" ")
    );
  }
  return svg.outerHTML;
}

function escapeHtml(value) {
  return String(value == null ? "" : value)
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
}

if (!customElements.get("cartelemetry-history-card")) {
  customElements.define("cartelemetry-history-card", HistoryCard);
}

window.customCards = window.customCards || [];
if (!window.customCards.some((card) => card.type === "cartelemetry-history-card")) {
  window.customCards.push({
    type: "cartelemetry-history-card",
    name: "CARTelemetry History Card",
    description: "Read-only Recorder replay with map, car state and event log",
  });
}

export { HistoryCard, CARD_VERSION, isolateSvg, pathForSegments };
