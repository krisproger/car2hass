from pathlib import Path

CARD = (Path(__file__).parent.parent / "custom_components" / "cartelemetry" /
        "www" / "car-card.js").read_text(encoding="utf-8")


def test_byd_top_view_is_opt_in():
    assert "this._config.view" in CARD
    assert '"byd_top"' in CARD
    assert "if (!this._isBydTop())" in CARD


def test_byd_picture_is_fixed_and_rotation_free():
    assert "fixed=1" in CARD
    assert "v=0-" in CARD
    assert "_normalizeBydPicture" in CARD


def test_byd_visual_state_covers_all_groups():
    for key in ("driver_door", "passenger_door", "rear_left_door",
                "rear_right_door", "window_fl", "window_fr", "window_rl",
                "window_rr", "low_beam", "high_beam", "sidelights",
                "left_turn", "right_turn", "hazard", "brake_pedal"):
        assert key in CARD


def test_unknown_legend_text_is_present():
    assert "нет данных" in CARD


def test_byd_chip_text_uses_theme_color():
    on_rule = CARD.split(".byd-chip.on {", 1)[1].split("}", 1)[0]
    off_rule = CARD.split(".byd-chip.off {", 1)[1].split("}", 1)[0]
    assert "--primary-text-color" in on_rule
    assert "--primary-text-color" in off_rule
