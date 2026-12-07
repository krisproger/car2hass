"""Render the bundled car SVG rotated around its centre."""

from xml.etree import ElementTree as ET

SVG_NS = "http://www.w3.org/2000/svg"


def render_bearing_svg(source_svg: str, rotation: int | None) -> str:
    if rotation is None:
        return source_svg
    root = ET.fromstring(source_svg)
    group = ET.Element(f"{{{SVG_NS}}}g", {"transform": f"rotate({int(rotation)} 64 64)"})
    for child in list(root):
        root.remove(child)
        group.append(child)
    root.append(group)
    ET.register_namespace("", SVG_NS)
    return ET.tostring(root, encoding="unicode")
