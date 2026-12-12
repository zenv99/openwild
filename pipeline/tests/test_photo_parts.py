"""Part tags come from metadata, not guesses; galleries sort close-to-far."""
from openwild_pipeline.photo_parts import (
    order_photos,
    part_from_inat_annotations,
    stage_from_text,
)


def test_stage_from_text_uses_words_not_guesses():
    assert stage_from_text("Cocos nucifera (seedlings)") == "seedling"
    assert stage_from_text("seeds of coconut") == "fruit"
    assert stage_from_text("mature leaves") == "leaves"
    assert stage_from_text("flowering branch") == "flower"
    assert stage_from_text("flower buds") == "flower"
    assert stage_from_text("bark close-up") == "bark"
    assert stage_from_text("underside of the leaf") == "leaf_underside"
    assert stage_from_text("upper surface of the leaf") == "leaf_top"
    assert stage_from_text("Amanita muscaria gills") == "gills"
    assert stage_from_text("pore surface") == "gills"
    assert stage_from_text("pileus close-up") == "cap"
    assert stage_from_text("stipe and volva") == "stem"
    assert stage_from_text("plant habit") == "field"
    assert stage_from_text("in habitat") == "habitat"
    assert stage_from_text("a nice picture") is None
    assert stage_from_text("no evidence of flowering") is None
    assert stage_from_text("no flowers or fruits") is None
    assert stage_from_text("vegetative plant") is None
    assert stage_from_text("capacity chart") is None  # must not match 'cap'
    assert stage_from_text("operating system") is None  # must not match 'stem'


def test_inat_flowers_and_fruits_and_leaves():
    assert part_from_inat_annotations(
        [{"controlled_attribute_id": 12, "controlled_value_id": 13}]
    ) == "flower"
    assert part_from_inat_annotations(
        [{"controlled_attribute_id": 12, "controlled_value_id": 15}]
    ) == "flower"
    assert part_from_inat_annotations(
        [{"controlled_attribute_id": 12, "controlled_value_id": 14}]
    ) == "fruit"
    # 'No Flowers or Fruits' is not a leaf photo.
    assert part_from_inat_annotations(
        [{"controlled_attribute_id": 12, "controlled_value_id": 21}]
    ) is None
    assert part_from_inat_annotations(
        [{"controlled_attribute_id": 36, "controlled_value_id": 38}]
    ) == "leaves"
    assert part_from_inat_annotations(
        [{"controlled_attribute_id": 36, "controlled_value_id": 40}]
    ) is None
    # Flowers win when both flowers and leaves are annotated.
    assert part_from_inat_annotations([
        {"controlled_attribute_id": 36, "controlled_value_id": 38},
        {"controlled_attribute_id": 12, "controlled_value_id": 13},
    ]) == "flower"
    assert part_from_inat_annotations([]) is None


def test_plant_gallery_orders_close_to_far():
    photos = [
        {"url": "1", "stage": "field"},
        {"url": "2", "stage": "leaves"},
        {"url": "3", "stage": "flower"},
        {"url": "4", "stage": "unspecified"},
        {"url": "5", "stage": "bark"},
        {"url": "6", "stage": "fruit"},
        {"url": "7", "stage": "habitat"},
        {"url": "8", "stage": "leaf_underside"},
    ]
    got = [p["url"] for p in order_photos(photos, "Plantae")]
    # Flower exists, so it leads; untagged last.
    assert got == ["3", "6", "2", "8", "5", "1", "7", "4"]


def test_keeps_current_lead_when_no_flower_or_closeup():
    photos = [
        {"url": "lead", "stage": "field"},
        {"url": "leaf", "stage": "leaves"},
        {"url": "bark", "stage": "bark"},
        {"url": "?", "stage": "unspecified"},
    ]
    got = [p["url"] for p in order_photos(photos, "Plantae")]
    assert got[0] == "lead"
    assert got[1:] == ["leaf", "bark", "?"]


def test_fungus_gallery_orders_gills_then_cap_then_stem():
    photos = [
        {"url": "whole", "stage": "field"},
        {"url": "stem", "stage": "stem"},
        {"url": "gills", "stage": "gills"},
        {"url": "cap", "stage": "cap"},
        {"url": "?", "stage": "unspecified"},
    ]
    got = [p["url"] for p in order_photos(photos, "Fungi")]
    assert got == ["gills", "cap", "stem", "whole", "?"]


def test_garden_photos_stay_after_wild():
    photos = [
        {"url": "wild-leaf", "stage": "leaves"},
        {"url": "garden-flower", "stage": "flower", "garden": True},
        {"url": "wild-flower", "stage": "flower"},
    ]
    got = [p["url"] for p in order_photos(photos, "Plantae")]
    assert got == ["wild-flower", "wild-leaf", "garden-flower"]
