"""Run the automatic photo checks over submitted photos (GitHub issues and the app inbox).

  python -m openwild_pipeline.cli verify-photos --packs DIR [--issues issues.json] [--inbox INBOX]
         [--backfill] [--apply] [--log log.csv] [--out result.json]

Without --apply nothing on GitHub or in the inbox is changed; decisions are only written to the log
and the result JSON. --backfill also re-checks submissions that are already waiting in review/.
"""

from __future__ import annotations

import datetime as dt
import json
import os
import re
import tempfile
from pathlib import Path

import numpy as np

from . import config
from . import verify as V

_FOLDER = re.compile(r"(?:review/)?(?:reports|inbox)/[A-Za-z0-9_-]+/[A-Za-z0-9_.-]+/[A-Za-z0-9-]+")


class Runner:
    def __init__(self, packs: Path, cache: Path, plantnet: V.PlantNet, model: Path | None = None):
        self.packs_dir = packs
        self.cache = cache
        self.pn = plantnet
        self.model = model or (config.ANDROID_ASSETS / "embedder.tflite")
        self.packs: dict[str, V.Pack | None] = {}
        self.hashes: dict[str, V.HashIndex] = {}
        self.batch_hashes: list[tuple[int, str]] = []
        self.tmp = Path(tempfile.mkdtemp())

    def pack_path(self, region: str) -> Path | None:
        for name in (f"{region}.owpack",):
            p = self.packs_dir / name
            if p.exists():
                return p
        return None

    def pack(self, region: str) -> V.Pack | None:
        if region not in self.packs:
            p = self.pack_path(region)
            self.packs[region] = V.Pack(p) if p else None
        return self.packs[region]

    def index(self, region: str) -> V.HashIndex:
        if region not in self.hashes:
            self.hashes[region] = V.library_hashes(region, self.pack_path(region), self.cache)
        return self.hashes[region]

    def embed(self, blobs: list[bytes]) -> np.ndarray:
        from .freemodel import embed_tflite

        paths = []
        for k, b in enumerate(blobs):
            p = self.tmp / f"e{k}.jpg"
            p.write_bytes(b)
            paths.append(p)
        v = embed_tflite(paths, self.model).astype(np.float32)
        return v / (np.linalg.norm(v, axis=1, keepdims=True) + 1e-8)

    def check(self, *, source: str, sid: str, region: str, claimed: str, photos: list[tuple[str, str, bytes]],
              path: str = "") -> dict:
        """photos: (file name, stage/part, bytes). Returns a result dict including the log row."""
        pack = self.pack(region)
        info = pack.info(claimed) if pack else V.SpeciesInfo(claimed, False)
        quality = [V.check_quality(b, name) for name, _, b in photos]
        duplicates: list[str] = []
        index = self.index(region)
        seen_here: list[int] = []
        for (name, _, _), q in zip(photos, quality):
            if q.phash is None:
                continue
            d, owner = index.nearest(q.phash)
            if d <= V.DUP_HAMMING:
                duplicates.append(f"{name}: same as a library photo of {owner} (distance {d})")
            for h, other in self.batch_hashes:
                if V.hamming(h, q.phash) <= V.DUP_HAMMING and other != sid:
                    duplicates.append(f"{name}: same as a photo in submission {other} (distance {V.hamming(h, q.phash)})")
                    break
            seen_here.append(q.phash)
        self.batch_hashes += [(h, sid) for h in seen_here]

        usable = [b for (_, _, b), q in zip(photos, quality) if q.ok]
        usable_stages = [st for (_, st, _), q in zip(photos, quality) if q.ok]
        offline = None
        best_sim = None
        if pack and usable and self.model.exists():
            try:
                probs, best_sim = pack.offline_scores(self.embed(usable))
                offline = V.rank_claim(probs, pack.names, info.name if info.known else claimed)
            except Exception as e:  # noqa: BLE001
                offline = None
                print(f"VERIFY offline model failed: {e.__class__.__name__}", flush=True)
        pn = None
        fungi = (info.kingdom or "").lower() == "fungi"
        calls_before = self.pn.calls
        quality_dead = bool(quality) and all(not q.ok for q in quality)
        if usable and not fungi and not duplicates and not quality_dead and info.known:
            jpegs = [(j, V.organ_for(st)) for b, st in zip(usable, usable_stages) if (j := V.to_jpeg(b))]
            if jpegs:
                pn = V.plantnet_rank(self.pn.identify(jpegs), info.name)
        verdict = V.decide(claimed=info, n_photos=len(photos), quality=quality, duplicates=duplicates,
                           offline=offline, plantnet=pn, plantnet_note=self.pn.note)
        q_summary = "; ".join(
            f"{name}:{'ok' if q.ok else '/'.join(q.reasons)} blur={q.blur:.0f}" for (name, _, _), q in zip(photos, quality))
        row = {
            "time": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
            "path": path, "source": source, "id": sid, "region": region, "claimed": claimed,
            "kingdom": info.kingdom, "decision": verdict.decision, "reason": verdict.reason,
            "photos": len(photos), "quality": q_summary, "duplicate": " | ".join(duplicates),
            "offline_top": f"{offline['top']} {offline['top_score']}" if offline else "",
            "offline_claimed": offline["claimed_score"] if offline else "",
            "offline_margin": offline["margin"] if offline else "",
            "plantnet_top": f"{pn['top']} {pn['top_score']}" if pn else "",
            "plantnet_claimed": pn["claimed_score"] if pn else "",
            "plantnet_margin": pn["margin"] if pn else "",
            "plantnet_calls": self.pn.calls - calls_before, "safety": info.safety,
        }
        return {"decision": verdict.decision, "reason": verdict.reason, "offline": offline, "plantnet": pn,
                "duplicates": duplicates, "best_similarity": best_sim, "row": row}


# ---------------------------------------------------------------- GitHub issues

def github_issues(issues: list[dict], fetch, runner: Runner) -> list[dict]:
    from .community import parse_issue

    out = []
    for issue in issues:
        labels = {l["name"] if isinstance(l, dict) else str(l) for l in issue.get("labels", [])}
        if "approved" in labels:
            continue
        info = parse_issue(issue.get("body") or "")
        photos = []
        for k, (stage, url) in enumerate(info["images"]):
            try:
                photos.append((url.rsplit("/", 1)[-1][:60] or f"photo{k}", stage, fetch(url)))
            except Exception:  # noqa: BLE001
                photos.append((f"photo{k}", stage, b""))
        res = runner.check(source="github", sid=f"issue-{issue['number']}", region=info["region"],
                           claimed=info["species"], photos=photos, path=issue.get("html_url", ""))
        res.update({"number": issue["number"], "labels": sorted(labels), "species": info["species"],
                    "region": info["region"]})
        out.append(res)
    return out


# ---------------------------------------------------------------- inbox

def _report_claim(rep: dict, folder: Path, pack: V.Pack | None) -> str:
    from . import inbox as ib

    for key in ("chosen", "suggested", "guess", "species"):
        v = str(rep.get(key) or "").strip()
        if v and v.lower() != "unknown":
            if pack:
                r = ib.resolve_name(v, pack.by_name, {})
                if r:
                    return r
            return v
    slug = folder.parts[-2]
    if slug not in ("unknown", "error_report_other") and pack:
        for n in pack.names:
            if ib.slug(n) == slug:
                return n
    return ""


def inbox_folders(inbox: Path, backfill: bool) -> list[Path]:
    pats = ["reports/*/*/*", "inbox/*/*/*"]
    if backfill:
        pats += ["review/reports/*/*/*", "review/*/*/*"]
    found = []
    for pat in pats:
        for f in inbox.glob(pat):
            if f.is_dir() and ((f / "report.json").exists() or (f / "submission.json").exists()):
                found.append(f)
    return sorted(set(found), key=str)


def inbox_submissions(inbox: Path, runner: Runner, backfill: bool) -> list[dict]:
    from . import inbox as ib

    out = []
    for folder in inbox_folders(inbox, backfill):
        rel = str(folder.relative_to(inbox))
        region = folder.parts[-3]
        meta_file = folder / "submission.json" if (folder / "submission.json").exists() else folder / "report.json"
        try:
            rep = json.loads(meta_file.read_text(encoding="utf-8"))
        except Exception:  # noqa: BLE001
            continue
        pack = runner.pack(region)
        if meta_file.name == "submission.json":
            _, images = ib.read_submission(folder)
            claimed = str(rep.get("species") or "")
        else:
            images = []
            for ph in (rep.get("photos") or [])[:10]:
                fn = str(ph.get("file", ""))
                if ib._SAFE.match(fn) and (folder / fn).is_file() and (folder / fn).stat().st_size < 15_000_000:
                    images.append((fn, str(ph.get("part") or ph.get("stage") or "field"), (folder / fn).read_bytes()))
            claimed = _report_claim(rep, folder, pack)
        if not images:
            continue   # nothing photographic to check (text-only reports)
        if read_status(folder) and not backfill:
            continue   # already checked; --backfill checks again
        res = runner.check(source="inbox", sid=rel, region=region, claimed=claimed, photos=images, path=rel)
        res.update({"folder": rel, "kind": str(rep.get("kind") or "submission"), "species": claimed, "region": region,
                    "consent": rep.get("consent") is not False and rep.get("own_photos") is not False,
                    "in_review": rel.startswith("review/")})
        if not claimed and res["decision"] != V.AUTO_REJECT:
            res["decision"], res["reason"] = V.REVIEW, "no species name was given"
            res["row"]["decision"], res["row"]["reason"] = res["decision"], res["reason"]
        if not res["consent"] and res["decision"] == V.AUTO_APPROVE:
            res["decision"], res["reason"] = V.REVIEW, "the sender did not agree to share the photos"
            res["row"]["decision"], res["row"]["reason"] = res["decision"], res["reason"]
        out.append(res)
    return out


def write_inbox_status(inbox: Path, results: list[dict]) -> None:
    for r in results:
        folder = inbox / r["folder"]
        if folder.is_dir():
            (folder / "verify.json").write_text(json.dumps({
                "decision": r["decision"], "reason": r["reason"], "claimed": r["species"],
                "offline": r["offline"], "plantnet": r["plantnet"], "duplicates": r["duplicates"],
                "checked": r["row"]["time"],
            }, indent=1), encoding="utf-8")


def read_status(folder: Path) -> dict | None:
    p = folder / "verify.json"
    if not p.exists():
        return None
    try:
        return json.loads(p.read_text(encoding="utf-8"))
    except Exception:  # noqa: BLE001
        return None
