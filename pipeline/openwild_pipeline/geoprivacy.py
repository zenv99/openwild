"""Where a find may be shown in public. The private inbox keeps what the phone sent; public files never do.

Follows iNaturalist practice: a public location is only the 0.2 x 0.2 degree cell around the find (about 22 km),
never the spot itself, and nothing at all for plants and fungi that are threatened, protected or poached, or when
the plant is not yet confirmed. Extend SENSITIVE_GENERA / SENSITIVE_SPECIES when a taxon needs protecting.
"""

from __future__ import annotations

import math

CELL = 0.2

# Genera collected, poached or traded (CITES-listed or threatened in Indonesia and nearby). Whole genus withheld.
SENSITIVE_GENERA = {
    # orchids most often taken from the wild
    "paphiopedilum", "phalaenopsis", "dendrobium", "vanda", "grammatophyllum", "coelogyne", "bulbophyllum",
    "cymbidium", "aerides", "renanthera", "arachnis", "spathoglottis", "calanthe", "dendrochilum", "trichoglottis",
    # pitcher plants, parasitic giants, aroids
    "nepenthes", "rafflesia", "rhizanthes", "sapria", "amorphophallus",
    # scented and precious woods
    "santalum", "aquilaria", "gyrinops", "pterocarpus", "dalbergia", "diospyros", "intsia", "eusideroxylon",
    # cycads and tree ferns
    "cycas", "alsophila", "cyathea", "sphaeropteris", "cibotium",
    # fungi collected for sale
    "ophiocordyceps", "cordyceps",
}
SENSITIVE_SPECIES: set[str] = set()


def is_sensitive(name: str | None, status: str | None = None) -> bool:
    """True when a public location must be withheld: unknown plant, a listed taxon, or IUCN NT or worse."""
    n = " ".join(str(name or "").lower().split())
    if not n:
        return True
    if (status or "").strip().upper() in {"NT", "VU", "EN", "CR", "EW", "EX"}:
        return True
    return n in SENSITIVE_SPECIES or n.split(" ")[0] in SENSITIVE_GENERA


def _coord(v) -> float | None:
    if isinstance(v, bool) or not isinstance(v, (int, float)) or not math.isfinite(v):
        return None
    return float(v)


def public_area(lat, lon, name: str | None, status: str | None = None) -> str:
    """"lat,lon" of the centre of the 0.2-degree cell, or "" (no location, bad values, or a sensitive taxon)."""
    la, lo = _coord(lat), _coord(lon)
    if la is None or lo is None or not (-90 <= la <= 90 and -180 <= lo <= 180):
        return ""
    if is_sensitive(name, status):
        return ""
    def centre(v: float) -> float:
        return round(math.floor(v / CELL) * CELL + CELL / 2, 1)
    return f"{centre(la)},{centre(lo)}"
