"""Pure Lovelace resource URL helpers (no Home Assistant import)."""

CARD_FILES = ("car-card.js", "vehicle-card.js")


def resource_base(url: str) -> str:
    """Return the URL without its query string."""
    return str(url or "").split("?", 1)[0]


def target_url(url: str, base: str, version: str) -> str | None:
    """Return the current versioned URL for a known card resource, else None.

    Matches both the unversioned current path, an older ``?v=`` path and the
    legacy ``/cartelemetry/...`` path. The query is ignored for matching so a
    previous release cannot leave a second resource behind.
    """
    current = resource_base(url)
    for name in CARD_FILES:
        if current in (f"{base}/{name}", f"/cartelemetry/{name}"):
            return f"{base}/{name}?v={version}"
    return None
