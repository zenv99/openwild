"""Part/view tags for species photos, and the close-to-far display order.

Tags come only from source metadata (iNaturalist annotations, Wikimedia
categories or file names, GBIF life-stage / reproductiveCondition fields).
A photo with no such evidence stays untagged. Nothing here calls the network
at app run time; the app just reads the tag written into the pack.

Plant order: flower/bud, fruit/seed, leaf (top, then underside), stem/bark,
whole plant, habitat. Fungi: gills/pores and cap close-up, stem, whole
mushroom, habitat. Untagged photos are last. If a flower or close-up exists
it becomes the lead photo; otherwise the current lead stays first.
"""
from __future__ import annotations

import re

# Stored in the pack `photo.stage` column (schema version 1).
PLANT_PARTS = (
    "flower",           # flower or bud
    "fruit",            # fruit or seed
    "leaves",           # leaf, treated as the upper surface when side is unknown
    "leaf_top",
    "leaf_underside",
    "stem",
    "bark",
    "closeup",          # named close-up with no more specific part
    "seedling",
    "young",
    "field",            # whole plant (legacy name, kept for older packs)
    "habitat",
)
FUNGUS_PARTS = (
    "gills",            # gills, pores, or cap underside
    "cap",
    "closeup",
    "stem",
    "field",            # whole mushroom
    "habitat",
    "young",            # young fruit body or young plant
    "spore_print",      # spores, including microscope views of spores
    "bruising",         # blue or blue-green bruising on damaged tissue
)
# Not a photographed part of the living organism; never a lead photo.
SPECIAL_STAGES = (
    "unspecified",
    "pot",
    "related",
    "example",
    "exact_specimen",
    "specimen",
)
KNOWN_STAGES = set(PLANT_PARTS) | set(FUNGUS_PARTS) | set(SPECIAL_STAGES) | {"whole", "habit", "leaf"}

# iNaturalist controlled terms:
#   12 "Flowers and Fruits" (also called Plant Phenology): 13 Flowers, 14 Fruits or Seeds,
#      15 Flower Buds, 21 No Flowers or Fruits (blocking; not a part tag).
#   36 "Leaves": 37 Breaking Leaf Buds, 38 Green Leaves, 39 Colored Leaves,
#      40 No Live Leaves (not a part tag).
INAT_FLOWERS_AND_FRUITS = 12
INAT_LEAVES = 36
INAT_PART = {
    13: "flower",
    15: "flower",
    14: "fruit",
    37: "leaves",
    38: "leaves",
    39: "leaves",
}

# A flower or close-up may replace the current lead/hero photo.
HERO_PARTS = frozenset({"flower", "closeup", "gills", "cap"})
BORROWED_PARTS = frozenset({"related", "example", "exact_specimen", "specimen"})

# Lower is closer / earlier in the gallery.
_PLANT_RANK = {
    "flower": 0,
    "fruit": 1,
    "leaves": 2,
    "leaf": 2,
    "leaf_top": 2,
    "leaf_underside": 3,
    "stem": 4,
    "bark": 4,
    "closeup": 5,
    "seedling": 6,
    "field": 7,
    "whole": 7,
    "habit": 7,
    "habitat": 8,
    "unspecified": 90,
    "pot": 91,
    "related": 100,
    "example": 101,
    "exact_specimen": 102,
    "specimen": 103,
}
_FUNGUS_RANK = {
    "gills": 0,
    "cap": 1,
    "closeup": 1,
    "stem": 2,
    "bark": 2,
    "flower": 3,
    "fruit": 3,
    "leaves": 3,
    "leaf": 3,
    "leaf_top": 3,
    "leaf_underside": 3,
    "seedling": 4,
    "field": 5,
    "whole": 5,
    "habit": 5,
    "habitat": 6,
    "unspecified": 90,
    "pot": 91,
    "related": 100,
    "example": 101,
    "exact_specimen": 102,
    "specimen": 103,
}

# Specific parts first, so "bark close-up" is bark and "underside of leaves" is the underside.
# "No evidence of flowering" is checked before any flower/fruit word.
_NEG_FLOWER_FRUIT = re.compile(
    r"\b(?:no evidence(?:\s+of)?(?:\s+flowering)?|no flowers?(?:\s+or\s+fruits?)?|"
    r"not flowering|without flowers?)\b",
    re.I,
)
_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("leaf_underside", re.compile(
        r"\b(?:abaxial|leaf\s+underside|underside\s+of\s+(?:the\s+)?(?:leaf|leaves)|"
        r"lower\s+surface\s+of\s+(?:the\s+)?(?:leaf|leaves)|undersides?\s+of\s+leaves|"
        r"leaves?\s+\((?:abaxial|underside|lower)\)|leaf\s+lower\s+surface)\b",
        re.I,
    )),
    ("leaf_top", re.compile(
        r"\b(?:adaxial|leaf\s+top|upperside\s+of\s+(?:the\s+)?(?:leaf|leaves)|"
        r"upper\s+surface\s+of\s+(?:the\s+)?(?:leaf|leaves)|uppersides?\s+of\s+leaves|"
        r"leaves?\s+\((?:adaxial|upperside|upper)\)|leaf\s+upper\s+surface)\b",
        re.I,
    )),
    ("gills", re.compile(
        r"\b(?:gills?|lamellae?|lamella|pores?|poroid|hymenophore|tube\s+layer|"
        r"underside\s+of\s+(?:the\s+)?(?:cap|pileus)|cap\s+underside)\b",
        re.I,
    )),
    ("cap", re.compile(r"\b(?:pileus|cap(?:s)?)\b", re.I)),
    ("flower", re.compile(
        r"\b(?:flowers?|flowering|flower\s+buds?|blossoms?|inflorescences?|blooms?|florets?|petals?)\b",
        re.I,
    )),
    ("fruit", re.compile(
        r"\b(?:fruits?|fruiting|seeds?|berries|berry|pods?|cones?|drupes?|capsules?|nuts?)\b",
        re.I,
    )),
    ("seedling", re.compile(r"\b(?:seedlings?|saplings?|juveniles?|germinat\w*)\b", re.I)),
    ("bark", re.compile(r"\b(?:bark|trunks?|boles?)\b", re.I)),
    ("stem", re.compile(r"\b(?:stems?|stalks?|stipes?|twigs?|branches?|volva|annulus)\b", re.I)),
    ("habitat", re.compile(r"\b(?:habitats?|in\s+situ)\b", re.I)),
    ("field", re.compile(
        r"\b(?:habitus|growth\s+habit|plant\s+habit|whole\s+plants?|entire\s+plants?|"
        r"whole\s+mushrooms?|whole\s+sporocarps?)\b|(?<![a-z])habit(?![a-z])",
        re.I,
    )),
    ("leaves", re.compile(r"\b(?:leaves|leaf|foliage|fronds?)\b", re.I)),
    ("closeup", re.compile(r"\b(?:close[- ]?ups?|macros?)\b", re.I)),
)


def normalize_part(value: str | None) -> str:
    """Canonical pack stage, or 'unspecified' when the part is unknown."""
    if not value:
        return "unspecified"
    low = str(value).strip().lower().replace("-", "_").replace(" ", "_")
    aliases = {
        "leaf": "leaves",
        "leafs": "leaves",
        "leaf_upper": "leaf_top",
        "underside": "leaf_underside",
        "whole": "field",
        "habit": "field",
        "whole_plant": "field",
        "whole_mushroom": "field",
        "bud": "flower",
        "buds": "flower",
        "seed": "fruit",
        "seeds": "fruit",
        "pore": "gills",
        "pores": "gills",
    }
    low = aliases.get(low, low)
    return low if low in KNOWN_STAGES else "unspecified"


def stage_from_text(text: str | None) -> str | None:
    """Map a title, category, file name, or GBIF life-stage string to a part.

    Returns None when the text does not name a part. 'No evidence of flowering'
    and 'no flowers or fruits' are not a leaf (or any other) tag.
    """
    if not text:
        return None
    if _NEG_FLOWER_FRUIT.search(text):
        return None
    # Seedling contains 'seed'; match it before fruit.
    for part, rx in _PATTERNS:
        if rx.search(text):
            return part
    return None


def part_from_inat_annotations(annotations: list[dict] | None) -> str | None:
    """Part from iNaturalist 'Flowers and Fruits' / 'Leaves' annotations, or None.

    'No Flowers or Fruits' (21) and 'No Live Leaves' (40) do not name a photographed
    part, so they leave the photo untagged.
    """
    found: list[str] = []
    for a in annotations or []:
        attr = a.get("controlled_attribute_id")
        val = a.get("controlled_value_id")
        if attr == INAT_FLOWERS_AND_FRUITS or attr == INAT_LEAVES or val in INAT_PART:
            part = INAT_PART.get(val)
            if part and part not in found:
                found.append(part)
    if "flower" in found:
        return "flower"
    if "fruit" in found:
        return "fruit"
    if "leaves" in found:
        return "leaves"
    return None


def pack_stage(view: str | None) -> str:
    """Map a pipeline 'view' (habit, gills, pot, ...) onto the pack stage column."""
    if not view:
        return "unspecified"
    low = str(view).strip().lower()
    if low in ("habit", "whole", "whole_plant", "whole_mushroom"):
        return "field"
    if low == "pot":
        return "pot"
    return normalize_part(low)


def part_rank(stage: str | None, *, fungus: bool) -> int:
    table = _FUNGUS_RANK if fungus else _PLANT_RANK
    return table.get(normalize_part(stage), 90)


def is_hero_part(stage: str | None) -> bool:
    return normalize_part(stage) in HERO_PARTS


def is_borrowed_part(stage: str | None) -> bool:
    return normalize_part(stage) in BORROWED_PARTS


def is_garden_photo(photo: dict) -> bool:
    if photo.get("garden"):
        return True
    view = str(photo.get("view") or "").lower()
    stage = normalize_part(photo.get("stage"))
    return view == "pot" or stage == "pot" or "garden" in str(photo.get("source") or "").lower()


def order_photos(photos: list[dict], kingdom: str | None = None, *, stage_key: str = "stage") -> list[dict]:
    """Sort photos close-detail outward. Untagged last; garden after wild; borrowed last.

    If any non-borrowed flower or close-up exists, that group leads. Otherwise the
    current first photo stays the lead and the rest are sorted.
    """
    if not photos:
        return []
    fungus = (kingdom or "").lower() in ("fungi", "fungus")
    indexed = list(enumerate(photos))

    def part_of(p: dict) -> str:
        return normalize_part(p.get(stage_key) or p.get("view"))

    has_hero = any(
        is_hero_part(part_of(p)) and not is_borrowed_part(part_of(p))
        for _, p in indexed
    )

    def key(item: tuple[int, dict]) -> tuple[int, int, int]:
        i, p = item
        st = part_of(p)
        if is_borrowed_part(st):
            return (2, part_rank(st, fungus=fungus), i)
        if is_garden_photo(p):
            return (1, part_rank(st, fungus=fungus), i)
        if not has_hero and i == 0:
            return (0, -1, i)
        return (0, part_rank(st, fungus=fungus), i)

    return [p for _, p in sorted(indexed, key=key)]
