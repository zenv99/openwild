"""Restore the photo stores of hidden donor regions before a country pack is built, and fold their photos
into the country's own photo list.

Hidden finer regions (for example a hidden sub-region whose parent is a country) lend their photos, names
and votes to the country pack (regions.merged_donors). The build only sees them if
work/photos_commercial/<donor>/ is unpacked, which a fresh CI machine never has. This script downloads each
donor's <donor>.tar.part* from the "photo-store" release, unpacks it, and copies the donor photos that the
country's photos.csv does not already have into the country's folder, adding them to its photos.csv. That way
the pack gets them, and the country's saved photo store carries them on to the BioCLIP 2 build, which reads
only the country's own store.

A donor without a stored tarball is skipped. Usage: restore_donor_photos.py REGION
"""
from __future__ import annotations

import csv
import json
import os
import shutil
import subprocess
import sys
import tarfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from openwild_pipeline import config  # noqa: E402
from openwild_pipeline.regions import merged_donors, union_photo_rows  # noqa: E402

STORE = "photo-store"


def store_parts(donor: str) -> list[str]:
    out = subprocess.run(["gh", "release", "view", STORE, "--json", "assets"], capture_output=True, text=True)
    if out.returncode != 0:
        return []
    names = [a["name"] for a in json.loads(out.stdout)["assets"]]
    return sorted(n for n in names if n.startswith(f"{donor}.tar.part"))


class PartsReader:
    """Read the split tarball as one stream, downloading one part at a time to keep disk use low."""

    def __init__(self, parts: list[str], tmp: Path):
        self.parts, self.tmp, self.i, self.fh = parts, tmp, -1, None

    def _open_next(self) -> bool:
        if self.fh:
            self.fh.close()
            Path(self.fh.name).unlink(missing_ok=True)
        self.i += 1
        if self.i >= len(self.parts):
            return False
        name = self.parts[self.i]
        subprocess.run(["gh", "release", "download", STORE, "-p", name, "-D", str(self.tmp), "--clobber"], check=True)
        self.fh = open(self.tmp / name, "rb")
        return True

    def read(self, n: int = -1) -> bytes:
        if n is None or n < 0:
            chunks = []
            while True:
                b = self.read(1 << 20)
                if not b:
                    return b"".join(chunks)
                chunks.append(b)
        buf = b""
        while len(buf) < n:
            if self.fh is None and not self._open_next():
                break
            b = self.fh.read(n - len(buf))
            if not b:
                self.fh.close()
                Path(self.fh.name).unlink(missing_ok=True)
                self.fh = None
                if not self._open_next():
                    break
                continue
            buf += b
        return buf

    def close(self) -> None:
        if self.fh:
            self.fh.close()
            Path(self.fh.name).unlink(missing_ok=True)
            self.fh = None


def key(row: dict) -> tuple[str, str]:
    return ((row.get("scientific_name") or "").strip().lower(),
            (row.get("page") or row.get("url") or row.get("path") or "").strip())


def read_rows(path: Path) -> tuple[list[dict], list[str] | None]:
    if not path.exists():
        return [], None
    with open(path, encoding="utf-8", newline="") as fh:
        rd = csv.DictReader(fh)
        return list(rd), rd.fieldnames


def restore(region: str, donor: str) -> None:
    work = config.WORK / "photos_commercial"
    ddir = work / donor
    parts = store_parts(donor)
    if not parts:
        print(f"DONOR {donor}: no photo store yet, skipped")
        return
    tmp = Path("/tmp/donor-store")
    tmp.mkdir(parents=True, exist_ok=True)
    ddir.mkdir(parents=True, exist_ok=True)
    reader = PartsReader(parts, tmp)
    try:
        with tarfile.open(fileobj=reader, mode="r|") as tar:
            for m in tar:
                name = os.path.normpath(m.name)
                if name.startswith("..") or os.path.isabs(name) or not (m.isfile() or m.isdir()):
                    continue
                tar.extract(m, ddir, filter="data")
    finally:
        reader.close()
    drows, dfields = read_rows(ddir / "photos.csv")
    rdir = work / region
    rrows, rfields = read_rows(rdir / "photos.csv")
    have = {key(r) for r in rrows}
    fields = rfields or dfields
    (rdir / "img").mkdir(parents=True, exist_ok=True)
    added, missing = [], 0
    for row in drows:
        if key(row) in have:
            continue
        src = Path(row.get("path") or "")
        # Stored paths are absolute paths from the machine that collected them; the file sits under the donor dir.
        local = ddir / src.parent.name / src.name
        if not local.exists():
            missing += 1
            continue
        dest = rdir / "img" / f"donor-{donor}-{src.name}"
        if not dest.exists():
            shutil.copyfile(local, dest)
        new = {k: row.get(k, "") for k in fields}
        new["path"] = str((rdir / "img" / dest.name).resolve())
        added.append(new)
        have.add(key(row))
    if added and fields:
        merged = union_photo_rows(rrows + added)
        with open(rdir / "photos.csv", "w", encoding="utf-8", newline="") as fh:
            w = csv.DictWriter(fh, fieldnames=fields)
            w.writeheader()
            w.writerows(merged)
    print(f"DONOR {donor}: {len(drows)} stored photos, {len(added)} added to {region}, {missing} files missing")
    shutil.rmtree(ddir, ignore_errors=True)


def main() -> None:
    region = sys.argv[1]
    donors = merged_donors(region)
    if not donors:
        print(f"DONOR none for {region}")
        return
    for donor in donors:
        try:
            restore(region, donor)
        except Exception as e:  # noqa: BLE001  a donor problem must not lose the country's own build
            print(f"::warning::could not restore donor {donor}: {e!r}")


if __name__ == "__main__":
    main()
