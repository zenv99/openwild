"""Automatic checks for photos people submit, before they can join the public library.

Two paths feed the library:
  * GitHub issues labelled photo-contribution (normally a maintainer adds "approved");
  * photos sent from the app, filed by the relay in the private inbox repo under
    reports/<region>/<plant>/<id>/ (and inbox/<region>/<plant>/<id>/ submissions).

For every submission this module runs
  1. quality checks: readable, minimum size, blur (variance of the Laplacian), not a screenshot,
     not a herbarium sheet, and a perceptual-hash (pHash) near-duplicate check against the region's
     pack photos, the community library and the other photos of the same batch;
  2. a species check with two independent identifiers:
       * the offline model: the app's own on-device fingerprint model (DINOv2 ViT-S/14, embedder.tflite)
         matched against the region pack's prototypes and scored with the app's own confidence formula;
       * Pl@ntNet, called directly with the PLANTNET_API_KEY secret, with organ tags, at most 5 photos
         per call. Pl@ntNet does not identify fungi, so fungi use the offline model only and are never
         auto-approved;
  3. a decision: auto-approve, auto-reject or review (see decide()).

Deadly or toxic species and anything in the psychoactive collection always go to review.
Every decision and its scores are appended to a CSV log.
"""

from __future__ import annotations

import csv
import io
import json
import sqlite3
import urllib.error
import urllib.request
import uuid
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np

from . import config

# ---------------------------------------------------------------- thresholds

MIN_SIDE = 480            # shorter side in pixels; below this a photo is too small to identify from
BLUR_MIN = 60.0           # variance of the Laplacian (grey, long side scaled to 800 px). Library photos:
                          # 1st percentile about 75, 5th about 210, so 60 only catches clearly blurred shots.
DUP_HAMMING = 6           # pHash (64-bit) distance at or below this = the same picture (re-saved/resized)
SCORE_MIN = 0.85          # both identifiers must give the claimed species at least this score
MARGIN_MIN = 0.15         # ...and lead the runner-up by at least this much
CONFIDENT_OTHER = 0.85    # a different species named at or above this, with the margin, counts as confident
MAX_PHOTOS = 5            # Pl@ntNet accepts up to 5 images of one plant per request
DEFAULT_CALL_CAP = 25     # Pl@ntNet calls per run
QUOTA_RESERVE = 150       # never use Pl@ntNet when fewer than this many daily requests remain (the app shares the key)

AUTO_APPROVE, AUTO_REJECT, REVIEW = "auto-approve", "auto-reject", "review"

LOG_FIELDS = [
    "time", "path", "source", "id", "region", "claimed", "kingdom", "decision", "reason",
    "photos", "quality", "duplicate", "offline_top", "offline_claimed", "offline_margin",
    "plantnet_top", "plantnet_claimed", "plantnet_margin", "plantnet_calls", "safety",
]


# ---------------------------------------------------------------- image helpers

def _open(data: bytes):
    from PIL import Image, ImageOps

    Image.MAX_IMAGE_PIXELS = 60_000_000
    im = Image.open(io.BytesIO(data))
    fmt = im.format
    return im, fmt, ImageOps.exif_transpose(im)


def _gray(im, long_side: int = 800) -> np.ndarray:
    from PIL import Image

    g = im.convert("L")
    w, h = g.size
    s = long_side / max(w, h)
    if s < 1:
        g = g.resize((max(1, round(w * s)), max(1, round(h * s))), Image.BILINEAR)
    return np.asarray(g, dtype=np.float64)


def laplacian_variance(im) -> float:
    """Blur measure: variance of the 4-neighbour Laplacian. Low = blurred."""
    g = _gray(im)
    if min(g.shape) < 3:
        return 0.0
    lap = (-4 * g[1:-1, 1:-1] + g[:-2, 1:-1] + g[2:, 1:-1] + g[1:-1, :-2] + g[1:-1, 2:])
    return float(lap.var())


def _dct_matrix(n: int) -> np.ndarray:
    k = np.arange(n)
    m = np.cos(np.pi * (2 * k[None, :] + 1) * k[:, None] / (2 * n))
    m[0] *= 1 / np.sqrt(2)
    return m * np.sqrt(2 / n)


_DCT32 = _dct_matrix(32)


def phash(im) -> int:
    """64-bit DCT perceptual hash (pHash), as an int."""
    from PIL import Image

    g = np.asarray(im.convert("L").resize((32, 32), Image.LANCZOS), dtype=np.float64)
    d = _DCT32 @ g @ _DCT32.T
    low = d[:8, :8].flatten()
    med = np.median(low[1:])
    out = 0
    for b in low > med:
        out = (out << 1) | int(b)
    return out


def hamming(a: int, b: int) -> int:
    return int(bin(a ^ b).count("1"))


_SCREEN_SIZES = {  # common phone/tablet/desktop screenshot sizes (either orientation)
    (1080, 1920), (1080, 2340), (1080, 2400), (1440, 3200), (1170, 2532), (1179, 2556), (1284, 2778),
    (1290, 2796), (1125, 2436), (828, 1792), (750, 1334), (1242, 2688), (1536, 2048), (1620, 2160),
    (1920, 1080), (2560, 1440), (1366, 768), (1440, 900), (2880, 1800), (1280, 800),
}
_SCREEN_PAIRS = {(min(a, b), max(a, b)) for a, b in _SCREEN_SIZES}


def screenshot_signs(im, fmt: str | None, name: str = "") -> list[str]:
    """Signs that an image is a screenshot rather than a camera photo."""
    signs = []
    low_name = (name or "").lower()
    if "screenshot" in low_name or "screen shot" in low_name or "screen_shot" in low_name:
        signs.append("file name says screenshot")
    try:
        exif = im.getexif()
        text = " ".join(str(exif.get(t, "")) for t in (0x0131, 0x010F, 0x0110, 0x9286)).lower()
        if "screenshot" in text:
            signs.append("metadata says screenshot")
        has_camera = bool(exif.get(0x010F) or exif.get(0x0110))
    except Exception:  # noqa: BLE001
        has_camera = False
    w, h = im.size
    if (min(w, h), max(w, h)) in _SCREEN_PAIRS and not has_camera:
        signs.append("exact screen size and no camera metadata")
    if fmt == "PNG" and not has_camera:
        # Camera photos are JPEGs. A PNG without camera data that also has large flat areas is most
        # likely a screen capture (an app screen or a web page).
        g = _gray(im, 400)
        flat = float(np.mean(np.abs(np.diff(g, axis=1)) < 0.5))
        if flat > 0.35:
            signs.append("PNG with large flat areas and no camera metadata")
    return signs


@dataclass
class Quality:
    ok: bool
    reasons: list[str] = field(default_factory=list)
    width: int = 0
    height: int = 0
    blur: float = 0.0
    phash: int | None = None


def check_quality(data: bytes, name: str = "") -> Quality:
    try:
        raw, fmt, im = _open(data)
        im.load()
    except Exception:  # noqa: BLE001
        return Quality(False, ["not a readable image"])
    w, h = im.size
    q = Quality(True, width=w, height=h)
    if min(w, h) < MIN_SIDE:
        q.reasons.append(f"too small ({w}x{h})")
    q.blur = laplacian_variance(im)
    if q.blur < BLUR_MIN:
        q.reasons.append(f"too blurry ({q.blur:.0f})")
    if screenshot_signs(raw, fmt, name):
        q.reasons.append("looks like a screenshot")
    try:
        import tempfile

        from .commercial_photos import sheet_fraction

        with tempfile.NamedTemporaryFile(suffix=".img", delete=False) as fh:
            fh.write(data)
            tmp = Path(fh.name)
        try:
            if sheet_fraction(tmp) > 0.40:
                q.reasons.append("looks like a herbarium sheet or drawing")
        finally:
            tmp.unlink(missing_ok=True)
    except Exception:  # noqa: BLE001
        pass
    q.phash = phash(im)
    q.ok = not q.reasons
    return q


def to_jpeg(data: bytes, side: int = 1280) -> bytes | None:
    """Plain JPEG for Pl@ntNet (drops metadata), smaller side at most 'side'."""
    from PIL import Image

    try:
        _, _, im = _open(data)
        im = im.convert("RGB")
    except Exception:  # noqa: BLE001
        return None
    w, h = im.size
    s = side / min(w, h)
    if s < 1:
        im = im.resize((round(w * s), round(h * s)), Image.LANCZOS)
    out = io.BytesIO()
    im.save(out, "JPEG", quality=90)
    return out.getvalue()


# ---------------------------------------------------------------- library hashes

class HashIndex:
    """pHashes of library photos."""

    def __init__(self, hashes: list[int], owners: list[str]):
        self.hashes = np.array(hashes, dtype=np.uint64)
        self.owners = owners

    def nearest(self, h: int) -> tuple[int, str]:
        if not len(self.hashes):
            return 64, ""
        x = np.bitwise_xor(self.hashes, np.uint64(h))
        d = np.unpackbits(x.view(np.uint8).reshape(-1, 8), axis=1).sum(axis=1)
        i = int(np.argmin(d))
        return int(d[i]), self.owners[i]


def _signed(h: int) -> int:
    return h - (1 << 64) if h >= (1 << 63) else h


def library_hashes(region: str, pack: Path | None, cache_dir: Path) -> HashIndex:
    """Hash every photo in the region pack plus community photos stored in the repo (cached per pack version)."""
    from PIL import Image

    from .community import COMMUNITY

    cache_dir.mkdir(parents=True, exist_ok=True)
    version = "none"
    if pack and pack.exists():
        con = sqlite3.connect(pack)
        version = dict(con.execute("SELECT key, value FROM meta")).get("pack_version", "x")
        con.close()
    cache = cache_dir / f"phash-{region}-{version}.sqlite"
    if not cache.exists():
        rows = []
        if pack and pack.exists():
            con = sqlite3.connect(pack)
            names = dict(con.execute("SELECT id, scientific_name FROM species"))
            for sid, blob in con.execute("SELECT species_id, image FROM photo WHERE length(image) > 0"):
                try:
                    rows.append((_signed(phash(Image.open(io.BytesIO(blob)))), names.get(sid, "")))
                except Exception:  # noqa: BLE001
                    continue
            con.close()
        tmp = cache.with_suffix(".tmp")
        out = sqlite3.connect(tmp)
        out.execute("CREATE TABLE h (hash INTEGER, owner TEXT)")
        out.executemany("INSERT INTO h VALUES (?, ?)", rows)
        out.commit()
        out.close()
        tmp.replace(cache)
    con = sqlite3.connect(cache)
    rows = con.execute("SELECT hash, owner FROM h").fetchall()
    con.close()
    hashes = [r[0] & 0xFFFFFFFFFFFFFFFF for r in rows]
    owners = [r[1] for r in rows]
    csv_path = COMMUNITY / region / "community.csv"
    if csv_path.exists():
        for r in csv.DictReader(open(csv_path, encoding="utf-8")):
            p = config.REPO_ROOT / r["path"]
            if p.exists():
                try:
                    hashes.append(phash(Image.open(p)))
                    owners.append(r["scientific_name"])
                except Exception:  # noqa: BLE001
                    pass
    return HashIndex(hashes, owners)


# ---------------------------------------------------------------- species facts

@dataclass
class SpeciesInfo:
    name: str
    known: bool
    kingdom: str = ""
    safety: str = ""          # deadly | toxic | psychoactive | combinations with +
    sid: int | None = None


def psychoactive_names() -> set[str]:
    names: set[str] = set()
    p = config.ANDROID_ASSETS / "psychoactive" / "manifest.json"
    if p.exists():
        d = json.loads(p.read_text(encoding="utf-8"))
        for key in ("species", "lookalikes"):
            v = d.get(key) or {}
            names |= {str(n).lower() for n in (v.keys() if isinstance(v, dict) else v)}
    y = config.CURATED_DIR / "psychoactive.yaml"
    if y.exists():
        try:
            import yaml

            doc = yaml.safe_load(y.read_text(encoding="utf-8")) or []
            items = doc if isinstance(doc, list) else (doc.get("species") or doc.get("entries") or doc)
            if isinstance(items, dict):
                for k, v in items.items():
                    if isinstance(v, dict) and v.get("scientific_name"):
                        names.add(str(v["scientific_name"]).lower())
                    else:
                        names.add(str(k).lower())
            elif isinstance(items, list):
                for it in items:
                    if isinstance(it, dict) and it.get("scientific_name"):
                        names.add(str(it["scientific_name"]).lower())
                    elif isinstance(it, str):
                        names.add(it.lower())
        except Exception:  # noqa: BLE001
            pass
    return names


class Pack:
    """Region pack: species facts and the offline model's prototypes."""

    def __init__(self, path: Path):
        from .prototypes import dequantize

        self.con = sqlite3.connect(path)
        meta = dict(self.con.execute("SELECT key, value FROM meta"))
        self.params = {k: float(meta[k]) for k in ("temperature", "photo_alpha", "prior_beta", "open_set_threshold",
                                                    "high_threshold", "medium_threshold", "text_proto_penalty") if k in meta}
        rows = self.con.execute("SELECT id, scientific_name, kingdom FROM species ORDER BY id").fetchall()
        self.ids = [r[0] for r in rows]
        self.index = {sid: i for i, sid in enumerate(self.ids)}
        self.names = [r[1] for r in rows]
        self.by_name = {r[1].lower(): r[0] for r in rows}
        self.kingdom = {r[0]: r[2] for r in rows}
        pr = self.con.execute("SELECT species_id, vec, scale, kind FROM prototype").fetchall()
        self.p_species = np.array([self.index[r[0]] for r in pr], dtype=np.int64)
        self.p_text = np.array([r[3] == "text" for r in pr], dtype=bool)
        self.p_vecs = np.stack([dequantize(r[1], r[2]) for r in pr]) if pr else np.zeros((0, 384), np.float32)
        self.p_vecs /= np.linalg.norm(self.p_vecs, axis=1, keepdims=True) + 1e-8
        self.psycho = psychoactive_names()

    def info(self, name: str) -> SpeciesInfo:
        from .danger_photos import content_tag

        sid = self.by_name.get((name or "").strip().lower())
        psycho = (name or "").strip().lower() in self.psycho
        if sid is None:
            return SpeciesInfo(name, False, safety="psychoactive" if psycho else "")
        row = self.con.execute("SELECT json FROM content WHERE species_id = ?", (sid,)).fetchone()
        content = json.loads(row[0]) if row and row[0] else None
        safety = content_tag(content)
        if psycho or self.names[self.index[sid]].lower() in self.psycho:
            safety = (safety + "+psychoactive") if safety else "psychoactive"
        return SpeciesInfo(self.names[self.index[sid]], True, self.kingdom.get(sid, ""), safety, sid)

    def offline_scores(self, embs: np.ndarray) -> tuple[np.ndarray, float]:
        """(probability per species, best similarity) from the app's confidence formula, without the
        observation prior, so the score reflects the photos only."""
        from .confidence import Params, log_softmax, species_similarity

        prm = Params(**{k: v for k, v in self.params.items() if k in Params.__dataclass_fields__})
        sim = species_similarity(embs.astype(np.float64), self.p_vecs, self.p_species, self.p_text,
                                 len(self.ids), prm.text_proto_penalty)
        has = np.isfinite(sim).any(axis=0)
        z = np.where(np.isfinite(sim), sim / prm.temperature, -1e9)
        lp = log_softmax(z, axis=1)
        fused = prm.photo_alpha * lp.sum(0)
        fused = np.where(has, fused, -1e9)
        finite = sim[np.isfinite(sim)]
        best = float(finite.max()) if finite.size else 0.0
        return np.exp(log_softmax(fused)), best


def rank_claim(probs: np.ndarray, names: list[str], claimed: str) -> dict:
    order = np.argsort(-probs, kind="stable")
    top = int(order[0])
    second = int(order[1]) if len(order) > 1 else top
    cl = (claimed or "").strip().lower()
    ci = next((i for i, n in enumerate(names) if n.lower() == cl), None)
    claimed_p = float(probs[ci]) if ci is not None else 0.0
    top_is_claim = ci is not None and top == ci
    if top_is_claim:
        margin = float(probs[top] - probs[second]) if second != top else float(probs[top])
    else:
        margin = float(probs[top] - claimed_p)
    return {"top": names[top], "top_score": round(float(probs[top]), 4), "claimed_score": round(claimed_p, 4),
            "top_is_claim": bool(top_is_claim), "margin": round(margin, 4)}


# ---------------------------------------------------------------- Pl@ntNet

_ORGAN = {"leaf": "leaf", "leaves": "leaf", "leaf_top": "leaf", "leaf_underside": "leaf", "seedling": "leaf",
          "flower": "flower", "fruit": "fruit", "flower_fruit": "fruit", "seed": "fruit", "bark": "bark",
          "stem": "bark"}


def organ_for(stage: str) -> str:
    return _ORGAN.get((stage or "").lower(), "auto")


class PlantNet:
    def __init__(self, key: str | None, cap: int = DEFAULT_CALL_CAP, reserve: int = QUOTA_RESERVE):
        self.key = key or ""
        self.cap = cap
        self.reserve = reserve
        self.calls = 0
        self.remaining: int | None = None
        self.note = "" if self.key else "no Pl@ntNet key"

    def quota_ok(self) -> bool:
        if self.remaining is None:
            try:
                req = urllib.request.Request("https://my-api.plantnet.org/v2/quota/daily?api-key=" + self.key)
                with urllib.request.urlopen(req, timeout=20) as r:
                    d = json.loads(r.read())
                self.remaining = int(d["quota"]["identify"]["remaining"])
            except Exception:  # noqa: BLE001
                return True   # quota endpoint unavailable: the per-run cap still applies
        return self.remaining > self.reserve

    def identify(self, photos: list[tuple[bytes, str]]) -> dict | None:
        """One identification from up to 5 photos. Returns {"results": [(name, score)]} or None."""
        if not self.key:
            return None
        if self.calls >= self.cap:
            self.note = f"per-run cap of {self.cap} Pl@ntNet calls reached"
            return None
        if not self.quota_ok():
            self.note = f"Pl@ntNet quota low ({self.remaining} left, reserve {self.reserve})"
            return None
        photos = photos[:MAX_PHOTOS]
        boundary = uuid.uuid4().hex
        crlf = b"\r\n"
        body = io.BytesIO()
        for _, organ in photos:
            body.write(b"--" + boundary.encode() + crlf)
            body.write(b'Content-Disposition: form-data; name="organs"' + crlf + crlf + organ.encode() + crlf)
        for i, (jpg, _) in enumerate(photos):
            body.write(b"--" + boundary.encode() + crlf)
            body.write(f'Content-Disposition: form-data; name="images"; filename="p{i}.jpg"'.encode() + crlf)
            body.write(b"Content-Type: image/jpeg" + crlf + crlf + jpg + crlf)
        body.write(b"--" + boundary.encode() + b"--" + crlf)
        url = "https://my-api.plantnet.org/v2/identify/all?lang=en&nb-results=10&api-key=" + self.key
        req = urllib.request.Request(url, data=body.getvalue(), method="POST",
                                     headers={"Content-Type": f"multipart/form-data; boundary={boundary}"})
        self.calls += 1
        if self.remaining is not None:
            self.remaining -= 1
        try:
            with urllib.request.urlopen(req, timeout=40) as r:
                d = json.loads(r.read())
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return {"results": [], "rejected": True}
            self.note = f"Pl@ntNet error {e.code}"
            return None
        except Exception as e:  # noqa: BLE001
            self.note = f"Pl@ntNet unreachable ({e.__class__.__name__})"
            return None
        res = []
        for x in d.get("results", []):
            n = (x.get("species") or {}).get("scientificNameWithoutAuthor") or ""
            res.append((n, float(x.get("score") or 0)))
        if "remainingIdentificationRequests" in d:
            try:
                self.remaining = int(d["remainingIdentificationRequests"])
            except Exception:  # noqa: BLE001
                pass
        return {"results": res, "rejected": False}


def plantnet_rank(res: dict | None, claimed: str) -> dict | None:
    if res is None:
        return None
    results = res.get("results") or []
    if not results:
        return {"top": "", "top_score": 0.0, "claimed_score": 0.0, "top_is_claim": False, "margin": 0.0,
                "rejected": bool(res.get("rejected"))}
    names = [n for n, _ in results]
    probs = np.array([s for _, s in results], dtype=np.float64)
    out = rank_claim(probs, names, claimed)
    cl = (claimed or "").strip().lower()
    if not out["top_is_claim"] and cl not in {n.lower() for n in names}:
        out["margin"] = round(float(probs[0]), 4)   # claimed species below every returned result
    out["rejected"] = False
    return out


# ---------------------------------------------------------------- decision

@dataclass
class Verdict:
    decision: str
    reason: str


def _confident_other(r: dict | None) -> bool:
    return bool(r) and not r["top_is_claim"] and bool(r["top"]) and r["top_score"] >= CONFIDENT_OTHER \
        and r["margin"] >= MARGIN_MIN


def _supports(r: dict | None) -> bool:
    return bool(r) and r["top_is_claim"] and r["claimed_score"] >= SCORE_MIN and r["margin"] >= MARGIN_MIN


def decide(*, claimed: SpeciesInfo, n_photos: int, quality: list[Quality], duplicates: list[str],
           offline: dict | None, plantnet: dict | None, plantnet_note: str = "") -> Verdict:
    """Pure decision logic.

    quality: per photo. duplicates: photos that match a library photo or an earlier photo of the batch.
    offline / plantnet: rank_claim dicts (plantnet None = not available).
    """
    if n_photos == 0:
        return Verdict(AUTO_REJECT, "no photos were attached")
    if duplicates:
        return Verdict(AUTO_REJECT, "a photo is a copy of one already in the library or sent before")
    bad = [q for q in quality if not q.ok]
    if quality and len(bad) == len(quality):
        why = sorted({r.split(" (")[0] for q in bad for r in q.reasons})
        return Verdict(AUTO_REJECT, "the photos can't be used: " + ", ".join(why))
    fungi = (claimed.kingdom or "").lower() == "fungi"
    if not fungi and _confident_other(offline) and _confident_other(plantnet):
        return Verdict(AUTO_REJECT, f"both checks identify a different species ({offline['top']}; {plantnet['top']})")
    if bad:
        return Verdict(REVIEW, "some photos failed the quality checks")
    if not claimed.known:
        return Verdict(REVIEW, "the named species is not in this region's library")
    if fungi:
        if _confident_other(offline):
            return Verdict(REVIEW, f"fungi are always checked by a person; the offline check suggests {offline['top']}")
        return Verdict(REVIEW, "fungi are always checked by a person")
    if _supports(offline) and _supports(plantnet):
        if claimed.safety:
            return Verdict(REVIEW, f"both checks agree, but this species is {claimed.safety.replace('+', ' and ')}")
        return Verdict(AUTO_APPROVE, "both checks agree on the named species with high scores")
    if plantnet is None:
        return Verdict(REVIEW, "no Pl@ntNet result" + (f" ({plantnet_note})" if plantnet_note else ""))
    return Verdict(REVIEW, "the checks do not both clearly confirm the named species")


# ---------------------------------------------------------------- log

def append_log(path: Path, rows: list[dict]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    new = not path.exists()
    with open(path, "a", newline="", encoding="utf-8") as fh:
        w = csv.DictWriter(fh, fieldnames=LOG_FIELDS)
        if new:
            w.writeheader()
        for r in rows:
            w.writerow({k: r.get(k, "") for k in LOG_FIELDS})
