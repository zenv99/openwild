"""Decision rules for automatic checks of submitted photos."""

import io

import numpy as np
import pytest

from openwild_pipeline import verify as V


def sp(name="Mangifera indica", known=True, kingdom="Plantae", safety=""):
    return V.SpeciesInfo(name, known, kingdom, safety)


def rank(top, top_score, claimed_score, top_is_claim, margin):
    return {"top": top, "top_score": top_score, "claimed_score": claimed_score,
            "top_is_claim": top_is_claim, "margin": margin}


GOOD = rank("Mangifera indica", 0.95, 0.95, True, 0.6)
OTHER = rank("Ficus benjamina", 0.93, 0.01, False, 0.92)
WEAK = rank("Mangifera indica", 0.6, 0.6, True, 0.2)
OKQ = V.Quality(True)
BADQ = V.Quality(False, ["too blurry (12)"])


def d(**kw):
    base = dict(claimed=sp(), n_photos=2, quality=[OKQ, OKQ], duplicates=[], offline=GOOD, plantnet=GOOD)
    base.update(kw)
    return V.decide(**base)


def test_auto_approve_when_both_agree():
    assert d().decision == V.AUTO_APPROVE


def test_review_when_only_one_agrees():
    assert d(plantnet=WEAK).decision == V.REVIEW
    assert d(offline=WEAK).decision == V.REVIEW


def test_review_when_margin_small():
    close = rank("Mangifera indica", 0.9, 0.9, True, 0.05)
    assert d(offline=close).decision == V.REVIEW


def test_review_when_plantnet_missing():
    v = d(plantnet=None, plantnet_note="no Pl@ntNet key")
    assert v.decision == V.REVIEW and "Pl@ntNet" in v.reason


def test_reject_when_both_confidently_other():
    assert d(offline=OTHER, plantnet=OTHER).decision == V.AUTO_REJECT


def test_review_when_only_one_confidently_other():
    assert d(offline=OTHER, plantnet=WEAK).decision == V.REVIEW


def test_reject_duplicates_and_bad_quality():
    assert d(duplicates=["copy"]).decision == V.AUTO_REJECT
    assert d(quality=[BADQ, BADQ]).decision == V.AUTO_REJECT
    assert d(quality=[BADQ, OKQ]).decision == V.REVIEW
    assert d(n_photos=0, quality=[]).decision == V.AUTO_REJECT


def test_fungi_never_auto_approved():
    f = sp("Psilocybe cubensis", kingdom="Fungi")
    assert d(claimed=f, plantnet=None).decision == V.REVIEW
    assert d(claimed=f, offline=OTHER, plantnet=None).decision == V.REVIEW


def test_safety_species_go_to_review():
    for s in ("deadly", "toxic", "psychoactive", "deadly+psychoactive"):
        assert d(claimed=sp(safety=s)).decision == V.REVIEW


def test_unknown_species_review():
    assert d(claimed=sp("Unknown plant", known=False)).decision == V.REVIEW


def _img(kind, size=(900, 700)):
    from PIL import Image, ImageFilter

    rng = np.random.default_rng(1)
    if kind == "noise":
        a = rng.integers(0, 255, (size[1], size[0], 3), dtype=np.uint8)
        im = Image.fromarray(a)
    elif kind == "blur":
        a = rng.integers(0, 255, (size[1], size[0], 3), dtype=np.uint8)
        im = Image.fromarray(a).filter(ImageFilter.GaussianBlur(12))
    elif kind == "flat":
        im = Image.new("RGB", size, (250, 250, 250))
    out = io.BytesIO()
    im.save(out, "PNG" if kind == "flat" else "JPEG", quality=92)
    return out.getvalue()


def test_quality_sharp_blur_small_screenshot():
    assert V.check_quality(_img("noise")).ok
    q = V.check_quality(_img("blur"))
    assert not q.ok and any("blurry" in r for r in q.reasons)
    q = V.check_quality(_img("noise", (300, 200)))
    assert not q.ok and any("small" in r for r in q.reasons)
    q = V.check_quality(_img("noise"), "Screenshot_2026.png")
    assert not q.ok and any("screenshot" in r for r in q.reasons)
    assert not V.check_quality(b"not an image").ok


def test_phash_near_duplicates():
    from PIL import Image

    a = _img("noise")
    im = Image.open(io.BytesIO(a))
    out = io.BytesIO()
    im.resize((600, 466)).save(out, "JPEG", quality=60)
    h1, h2 = V.phash(im), V.phash(Image.open(io.BytesIO(out.getvalue())))
    assert V.hamming(h1, h2) <= V.DUP_HAMMING
    other = V.phash(Image.open(io.BytesIO(_img("blur"))))
    idx = V.HashIndex([h1], ["Mangifera indica"])
    assert idx.nearest(h2)[0] <= V.DUP_HAMMING
    assert idx.nearest(other)[0] > V.DUP_HAMMING


def test_rank_claim():
    probs = np.array([0.1, 0.8, 0.1])
    r = V.rank_claim(probs, ["A b", "C d", "E f"], "c d")
    assert r["top_is_claim"] and r["margin"] == pytest.approx(0.7)
    r = V.rank_claim(probs, ["A b", "C d", "E f"], "A b")
    assert not r["top_is_claim"] and r["margin"] == pytest.approx(0.7)


def test_organs():
    assert V.organ_for("leaf_underside") == "leaf"
    assert V.organ_for("flower_fruit") == "fruit"
    assert V.organ_for("whole") == "auto"


def test_plantnet_call_cap_without_network():
    pn = V.PlantNet("x", cap=0)
    assert pn.identify([(b"jpg", "leaf")]) is None and "cap" in pn.note
    assert V.PlantNet(None).identify([(b"jpg", "leaf")]) is None
