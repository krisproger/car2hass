"""Render the bundled car SVG rotated around its centre."""

from xml.etree import ElementTree as ET

SVG_NS = "http://www.w3.org/2000/svg"


def bearing_rotation_for_request(rotation: int | None, fixed: str | None) -> int | None:
    if fixed in ("1", "true"):
        return 0
    return rotation


def render_bearing_svg(source_svg: str, rotation: int | None,
                       attributes: dict | None = None,
                       center: tuple[int, int] = (64, 64)) -> str:
    if rotation is None and not attributes:
        return source_svg
    root = ET.fromstring(source_svg)
    for key, value in (attributes or {}).items():
        root.set("data-" + str(key), str(value))
    cx, cy = center
    azimuth = root.find(f".//{{{SVG_NS}}}g[@id='byd-azimuth']")
    if azimuth is not None:
        if rotation is not None:
            azimuth.set("transform", f"rotate({int(rotation)} {cx} {cy})")
    elif rotation is not None:
        group = ET.Element(
            f"{{{SVG_NS}}}g",
            {"transform": f"rotate({int(rotation)} {cx} {cy})"},
        )
        for child in list(root):
            root.remove(child)
            group.append(child)
        root.append(group)
    ET.register_namespace("", SVG_NS)
    return ET.tostring(root, encoding="unicode")
