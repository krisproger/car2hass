# История автомобиля (Recorder)

Карточка **`custom:cartelemetry-history-card`** проигрывает историю одного
автомобиля из Recorder Home Assistant: маршрут, скорость/курс, состояние
кузова и журнал событий на общей шкале времени. Карточка только читает
историю — она не вызывает команды, не записывает сущности и не создаёт события
автоматизаций или геозон.

## Установка

Карточка входит в интеграцию CARTelemetry и копируется в
`www/community/cartelemetry-card/`. Ресурс
`/local/community/cartelemetry-card/history-card.js?v=<версия>` регистрируется
автоматически. Если карточка не появилась:

1. Настройки → Панели управления → ⋮ → Ресурсы.
2. Добавьте `JavaScript Module` с URL
   `/local/community/cartelemetry-card/history-card.js?v=<версия>`.
3. Обновите страницу (Ctrl+F5).

В YAML-режиме Lovelace ресурсы не обновляются автоматически — добавьте
`?v=<версия>` вручную.

## Пример конфигурации

```yaml
type: custom:cartelemetry-history-card
car: bydsongpro
tracker: device_tracker.bydsongpro_location_2
title: История автомобиля
# Необязательные переопределения сущностей:
entities:
  speed: sensor.bydsongpro_speed
  driver_door: binary_sensor.bydsongpro_driver_door
  passenger_door: binary_sensor.bydsongpro_passenger_door
  rear_left_door: binary_sensor.bydsongpro_rear_left_door
  rear_right_door: binary_sensor.bydsongpro_rear_right_door
  window_fl: sensor.bydsongpro_window_fl
  window_fr: sensor.bydsongpro_window_fr
  window_rl: sensor.bydsongpro_window_rl
  window_rr: sensor.bydsongpro_window_rr
  low_beam: binary_sensor.bydsongpro_low_beam
  high_beam: binary_sensor.bydsongpro_high_beam
  sidelights: binary_sensor.bydsongpro_sidelights
  left_turn: binary_sensor.bydsongpro_left_turn
  right_turn: binary_sensor.bydsongpro_right_turn
  hazard: binary_sensor.bydsongpro_hazard
  brake_pedal: sensor.bydsongpro_brake_pedal_depth
  engine_rpm: sensor.bydsongpro_engine_rpm
brake_on: 5          # % включения стоп-сигналов
brake_off: 2         # % выключения
brake_scale: 1       # 100, если источник отдаёт долю 0..1 вместо процентов
gap_seconds: 60      # разрыв линии GPS
jump_meters: 500     # скачок GPS
rotate_car: false    # машина носом вверх; азимут на маркере карты
map_mode: auto       # auto | tiles | schematic
# tile_url: "/api/map_tiles/raster/{z}/{x}/{y}.png?token={token}"
# tile_attribution: "© OpenStreetMap"
# start: "2026-12-12T18:25:00+07:00"   # фиксированное окно (необязательно)
# end: "2026-12-12T18:40:00+07:00"
```

`car` и `tracker` — взаимозаменяемые способы привязки; достаточно одного.
`tracker` рекомендуется: по его `device_id` карточка находит остальные
сущности. Если `tracker` не задан, используются
`device_tracker.<car>_location_2`, `device_tracker.<car>_location`, затем
`device_tracker.<car>_tracker` и трекер интеграции с `unique_id`, оканчивающимся
на `_tracker` (по имени устройства).

Имена сущностей в примере — для англоязычного интерфейса. При русском
интерфейсе `entity_id` могут отличаться; блок `entities` необязателен, и в этом
случае карточка находит сигналы по `unique_id` (панель «Источники» показывает
фактические имена).

## Источники и переименование

- Трекер: `config.tracker` → `device_tracker.<car>_location_2` →
  `device_tracker.<car>_location` → `device_tracker.<car>_tracker` → трекер
  интеграции (`_tracker` + имя устройства) → любой `device_tracker` с
  координатами.
- Остальные сигналы: явный `entities.<key>` → сущность с `unique_id`,
  заканчивающимся `_<key>`, на устройстве трекера/главном устройстве →
  `<domain>.<car>_<key>` (для педали тормоза также поддерживается фактический
  `sensor.<car>_brake_pedal_depth`; датчик отдельного OBD-источника не
  подменяет основной).
- `unique_id` интеграции — `<entry_id>_<key>`, поэтому переименование
  `entity_id` не ломает привязку.
- Панель **«Источники»** показывает фактический `entity_id`, `unique_id` и
  статус: `ok`, `нет данных`, `отключено`. Если сигнал отсутствует, карточка
  показывает «Нет данных» и не подставляет закрытое/выключенное состояние.

Исторический GPS для BYD подтверждён в
`device_tracker.bydsongpro_location_2`. GPS разных трекеров автоматически не
объединяется.

## Recorder и доступность сигналов

Recorder хранит изменения состояний включённых сущностей. Если сущность
отключена (`disabled_by`), скрыта или никогда не получала значение, истории
нет. Неядерные сенсоры интеграции могут быть отключены по умолчанию — включите
их в реестре сущностей, чтобы будущие изменения записывались.

Частые причины «Нет данных»:

- `brake_pedal` есть только у DiPlus/Voyah; на ADB-only машине история педали
  отсутствует.
- `sidelights`, `left_turn`, `right_turn`, `hazard` — источник-зависимые
  сигналы; если канал их не отдаёт, они не попадут в Recorder.
- `engine_rpm` есть у BYD; `engine_status` — резервный Voyah-сигнал.
- Сущность создана, но была отключена — истории за период нет.

Карточка не меняет Recorder и не включает запись сама. Для будущей истории
включите нужную сущность; для диагностики откройте «Источники».

## Соответствие сигналов

| Часть | Ключи | SVG |
|-------|-------|-----|
| Двери | `driver_door`, `passenger_door`, `rear_left_door`, `rear_right_door` | `data-door-fl/fr/rl/rr` |
| Окна | `window_fl/fr/rl/rr` (`0` = закрыто) | `data-window-*` |
| Фары | `low_beam`, `high_beam` | `data-headlights` |
| Габариты | `sidelights` | `data-tail-lights` |
| Стопы | `brake_pedal` | `data-brake-lights` |
| Поворотники | `left_turn`, `right_turn`, `hazard` | `data-turn-left/right` |
| Двигатель | `engine_rpm`, `engine_status` | `data-engine-running` |
| Движение | `speed`, `location_speed` | `data-moving`, `--byd-motion-duration` |
| GPS | атрибуты трекера `latitude`, `longitude`, `speed`, `rotation`, `fix_time` | маршрут/маркер |

Стопы включаются при `brake_pedal >= brake_on` и выключаются при
`<= brake_off`; отсутствие сигнала — «Нет данных», а не «выключено».
Скорость не используется как замена педали. Интеграция объявляет
`brake_pedal` в процентах; если источник отдаёт долю 0…1, задайте
`brake_scale: 100` (карточка также распознаёт `unit_of_measurement` вида
`ratio`/`fraction`). Дым включается по
`engine_rpm > 0` (резерв `engine_status`).

## Время, маршрут и воспроизведение

- Период задаётся в часовом поясе Home Assistant; пояс показан в шапке.
  Быстрый выбор — последний час/сутки.
- История запрашивается через `history/history_during_period` от текущего
  пользователя, кусками; устаревшие ответы игнорируются, границы чанков
  дедуплицируются. Атрибуты трекера запрашиваются полностью (без
  `minimal_response`), иначе Recorder отдаёт координаты только для первой
  точки; для сигналов используется `minimal_response` без атрибутов.
- Для GPS используется время обновления `lu` (атрибуты меняются, состояние
  «home» — нет), `fix_time` — если он валиден; иначе время записи. Всё
  нормализуется в UTC.
- Карта: `map_mode: auto` использует штатный прокси тайлов Home Assistant
  (`/api/map_tiles/raster/...`, токен через `map_tiles/access_token`) — это
  та же подложка, что у карты HA, запросы идут на сервер HA, а не к
  стороннему сервису; внешних тайлов по умолчанию нет. `schematic` оставляет локальную SVG-схему с сеткой,
  севером и масштабной линейкой; `tiles` требует рабочего `map_tiles`, иначе
  карточка откатывается на схему. Свой слой можно задать через `tile_url`
  (`{z}/{x}/{y}`, при необходимости `{token}`); координаты маршрута в
  tile-запросы не попадают.
- Координаты проверяются до преобразования: `null`, пустые строки, пробелы,
  булевы значения, массивы/объекты и выход за диапазон (широта −90…90,
  долгота −180…180) отбрасываются. Числовые строки и `0` считаются
  валидными. Невалидная фиксация не участвует в линии, маркере и разрывах;
  при отсутствии валидных точек показывается «Нет данных GPS за период».
- Линия рвётся при паузе GPS больше `gap_seconds` или скачке больше
  `jump_meters`; последняя точка помечается как устаревшая.
- В v1 нет визуальной интерполяции: скорость, курс и маркер берут последнюю
  достоверную точку. Прямой переход к моменту и воспроизведение с начала
  дают одинаковый кадр.
- Фаза поворотников считается от времени проигрывания; pause/seek точные,
  оба поворотника мигают синхронно (аварийка — вместе).
- Машина по умолчанию носом вверх; азимут показывает маркер карты.
  `rotate_car: true` поворачивает `#byd-azimuth` вокруг `195 255`.
- Журнал: двери, окна, свет, поворотники, стопы, двигатель, начало/конец
  движения. Одновременные изменения применяются одним кадром; фильтры по
  типу сигнала; клик по событию/точке маршрута переводит время.

## Ограничения

- Локальная схема вместо реальной карты; реальные тайлы — только отдельным
  opt-in с подложкой администратора.
- Нет визуального редактора в v1; конфигурация YAML.
- История ограничена Recorder (период хранения/очистки). Если начало периода
  обрезано, карточка показывает «История обрезана».
- Два экземпляра на одной странице поддерживаются; SVG-ID изолируются.
- Карточка только читает: команды, запись сущностей, геозоны и автоматизации
  не затрагиваются.
