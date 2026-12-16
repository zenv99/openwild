"""Account-free submitter trust for reports sent from the app.

The app sends `submitter`: a SHA-256 hash of the random id it made for itself on first use (no account, no device
ID). The raw id never reaches the inbox; if an older build ever sends one as `install_id`, it is hashed the same way
here and the raw value is never stored. The ledger lives only in the private inbox repo, at trust/submitters.json:

    {"version": 1, "submitters": {<hash>: {"first_seen": "YYYY-MM-DD", "background": "...",
                                            "events": {<report id>: "pending" | "confirmed" | "declined"}}}}

Score (0..1): the track record decides. A new install starts neutral at 0.5. Confirmed-out-of-reviewed is smoothed
with a Beta(2, 2) prior, and its say grows with the number of reviewed reports. The self-reported background only
nudges a newcomer (at most +0.05) and that nudge fades as reviews come in, so a proven record always outweighs it.
Only a maintainer's decision moves the score: approving a report (confirmed) or labelling it a wrong ID (declined).
"""

from __future__ import annotations

import datetime as _dt
import hashlib
import json
import re
from pathlib import Path

LEDGER = Path("trust") / "submitters.json"
SALT = "openwild-submitter-v1:"     # same prefix the app hashes with
NEUTRAL = 0.5
HASH = re.compile(r"[0-9a-f]{64}")
RAW_ID = re.compile(r"[0-9a-f]{32}")
REPORT_ID = re.compile(r"[0-9A-Za-z_-]{1,40}")
OUTCOMES = ("pending", "confirmed", "declined")

# Self-reported, unverified: a small head start for a newcomer, never more than a few confirmed reports are worth.
BACKGROUND_PRIOR = {
    "botanist": 0.05,
    "local_knowledge": 0.04,
    "forager": 0.03,
    "gardener": 0.03,
    "hobbyist": 0.01,
    "other": 0.0,
    "none": 0.0,
}


def hash_install_id(raw: str) -> str:
    return hashlib.sha256((SALT + raw).encode()).hexdigest()


def submitter_key(rep: dict) -> str | None:
    """The hashed submitter of a report, or None (older builds sent none)."""
    s = str(rep.get("submitter") or "").strip().lower()
    if HASH.fullmatch(s):
        return s
    raw = str(rep.get("install_id") or "").strip().lower()
    if RAW_ID.fullmatch(raw):
        return hash_install_id(raw)
    return None


def background(rep: dict) -> str:
    b = str(rep.get("background") or "").strip().lower()
    return b if b in BACKGROUND_PRIOR else ""


def load(inbox: Path) -> dict:
    path = Path(inbox) / LEDGER
    try:
        d = json.loads(path.read_text(encoding="utf-8"))
        if isinstance(d, dict) and isinstance(d.get("submitters"), dict):
            return d
    except (FileNotFoundError, ValueError):
        pass
    return {"version": 1, "submitters": {}}


def save(inbox: Path, ledger: dict) -> Path:
    path = Path(inbox) / LEDGER
    path.parent.mkdir(parents=True, exist_ok=True)
    clean = {k: v for k, v in ledger.get("submitters", {}).items() if HASH.fullmatch(k)}
    path.write_text(json.dumps({"version": 1, "submitters": clean}, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    return path


def record(ledger: dict, key: str, report_id: str, outcome: str, bg: str, today: str) -> dict:
    """Note one report. A maintainer's decision is final; a weekly re-read (pending) never undoes it."""
    if not HASH.fullmatch(key or "") or not REPORT_ID.fullmatch(report_id or "") or outcome not in OUTCOMES:
        raise ValueError("bad trust record")
    entry = ledger.setdefault("submitters", {}).setdefault(key, {"first_seen": today, "background": "", "events": {}})
    if bg in BACKGROUND_PRIOR:
        entry["background"] = bg
    prev = entry["events"].get(report_id)
    if outcome != "pending" or prev is None:
        entry["events"][report_id] = outcome
    return entry


def counts(entry: dict | None) -> tuple[int, int, int]:
    """(sent, reviewed, confirmed)."""
    ev = list((entry or {}).get("events", {}).values())
    confirmed = sum(1 for e in ev if e == "confirmed")
    reviewed = confirmed + sum(1 for e in ev if e == "declined")
    return len(ev), reviewed, confirmed


def score(entry: dict | None) -> float:
    _, reviewed, confirmed = counts(entry)
    track = (confirmed + 2) / (reviewed + 4)          # Beta(2, 2): 0.5 with no history
    say = reviewed / (reviewed + 3)                   # how much the record counts so far
    head_start = BACKGROUND_PRIOR.get((entry or {}).get("background", ""), 0.0)
    s = NEUTRAL + say * (track - NEUTRAL) + (1 - say) * head_start
    return round(min(1.0, max(0.0, s)), 3)


def how_sure(rep: dict) -> int | None:
    v = rep.get("how_sure")
    if isinstance(v, bool):
        return None
    if isinstance(v, (int, float)) and float(v).is_integer() and 1 <= int(v) <= 5:
        return int(v)
    return None


def observed_on(rep: dict, today: str) -> str:
    """The day the plant was seen (YYYY-MM-DD) if the report carries a believable one, else "". Day precision only."""
    v = str(rep.get("observed_on") or "").strip()
    if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", v):
        return ""
    try:
        d = _dt.date.fromisoformat(v)
        limit = _dt.date.fromisoformat(today) + _dt.timedelta(days=1)
    except ValueError:
        return ""
    return v if _dt.date(2000, 1, 1) <= d <= limit else ""


PART = re.compile(r"[a-z][a-z0-9_]{0,23}")


def photo_parts(rep: dict) -> list[str]:
    """Which parts the photos show (flower, fruit, leaves ...), in order, once each: useful for flowering seasons."""
    out: list[str] = []
    for p in rep.get("photos") or []:
        part = str((p or {}).get("part") or "") if isinstance(p, dict) else ""
        if PART.fullmatch(part) and part not in out:
            out.append(part)
    return out


def seen_client(ledger: dict, key: str, client_id: str, folder: str) -> bool:
    """True when this send (client_id) was already filed under a different folder: a retry that reached us twice."""
    if not re.fullmatch(r"[0-9a-f]{32}", client_id or ""):
        return False
    entry = ledger.get("submitters", {}).get(key) or {}
    first = entry.get("clients", {}).get(client_id)
    return first is not None and first != folder


def note_client(ledger: dict, key: str, client_id: str, folder: str) -> None:
    if re.fullmatch(r"[0-9a-f]{32}", client_id or "") and key in ledger.get("submitters", {}):
        ledger["submitters"][key].setdefault("clients", {}).setdefault(client_id, folder)


def label_weight(trust: float | None, sure: int | None) -> float:
    """Weight of a candidate label: the sender's trust, scaled a little by how sure they said they were."""
    t = NEUTRAL if trust is None else trust
    s = 3 if sure is None else sure
    return round(t * (0.6 + 0.1 * s), 3)
