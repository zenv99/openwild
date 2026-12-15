import csv
import json

from openwild_pipeline import geoprivacy as geo
from openwild_pipeline import inbox as ib
from openwild_pipeline import trust as tr

H = "a" * 64


def test_new_install_is_neutral_and_record_beats_background():
    led = {"submitters": {}}
    e = tr.record(led, H, "r1", "pending", "botanist", "2026-12-15")
    assert tr.score(e) == 0.55            # small head start for a self-reported botanist
    assert tr.score(None) == 0.5
    for i in range(3):
        tr.record(led, H, f"w{i}", "declined", "botanist", "2026-12-15")
    assert tr.score(e) < 0.5              # three wrong IDs outweigh the claimed background
    good = tr.record(led, "b" * 64, "x", "pending", "none", "2026-12-15")
    for i in range(10):
        tr.record(led, "b" * 64, f"c{i}", "confirmed", "none", "2026-12-15")
    assert tr.score(good) > 0.75
    assert tr.counts(good) == (11, 10, 10)


def test_weekly_reread_never_undoes_a_decision():
    led = {"submitters": {}}
    tr.record(led, H, "r1", "confirmed", "", "d")
    e = tr.record(led, H, "r1", "pending", "", "d")
    assert e["events"]["r1"] == "confirmed"


def test_raw_install_id_is_hashed_and_bad_values_ignored(tmp_path):
    raw = "0123456789abcdef0123456789abcdef"
    key = tr.submitter_key({"install_id": raw})
    assert key == tr.hash_install_id(raw) and raw not in key
    assert tr.submitter_key({"submitter": H.upper()}) == H
    assert tr.submitter_key({"submitter": "../../etc"}) is None
    led = tr.load(tmp_path)
    tr.record(led, key, "r1", "pending", "", "d")
    led["submitters"][raw] = {"events": {}}           # never written: not a hash
    text = tr.save(tmp_path, led).read_text()
    assert raw not in text and key in text


def test_label_weight_and_how_sure():
    assert tr.how_sure({"how_sure": 5}) == 5
    assert tr.how_sure({"how_sure": 9}) is None and tr.how_sure({"how_sure": True}) is None
    assert tr.label_weight(None, None) == 0.45
    assert tr.label_weight(0.8, 5) > tr.label_weight(0.8, 1)


def test_public_area_is_a_cell_and_withheld_for_sensitive_or_unknown():
    assert geo.public_area(10.12345, 20.98765, "Hibiscus rosa-sinensis") == "10.1,20.9"
    assert geo.public_area(10.12345, 20.98765, "Paphiopedilum glaucophyllum") == ""
    assert geo.public_area(10.1, 20.9, "Santalum album") == ""
    assert geo.public_area(10.1, 20.9, "") == ""
    assert geo.public_area(10.1, 20.9, "Hibiscus rosa-sinensis", status="VU") == ""
    assert geo.public_area(None, 20.9, "Hibiscus rosa-sinensis") == ""


def test_public_candidate_row_has_no_exact_spot_or_submitter(tmp_path, monkeypatch):
    monkeypatch.setattr(ib, "COMMUNITY", tmp_path / "community")
    rep = {"kind": "online_id", "suggested": "Hibiscus rosa-sinensis", "lat": 10.1234567, "lon": 20.9876543,
           "location_accuracy_m": 6.0, "submitter": H, "how_sure": 4, "background": "gardener"}
    row = ib.candidate_from_report(rep, "ID-BA", "hibiscus rosa-sinensis", "reports/ID-BA/x/1", "2026-12-15", trust_score=0.7)
    ib.save_candidates("ID-BA", [row])
    text = (tmp_path / "community" / "ID-BA" / "candidate_labels.csv").read_text()
    assert H not in text and "10.123" not in text and "20.987" not in text
    got = next(csv.DictReader(open(tmp_path / "community" / "ID-BA" / "candidate_labels.csv")))
    assert got["area"] == "10.1,20.9" and got["how_sure"] == "4" and got["background"] == "gardener"
    assert got["trust"] == "0.700" and float(got["weight"]) == round(0.7 * 1.0, 3)


def test_old_candidate_file_gets_new_columns(tmp_path, monkeypatch):
    monkeypatch.setattr(ib, "COMMUNITY", tmp_path / "community")
    p = tmp_path / "community" / "ID-BA" / "candidate_labels.csv"
    p.parent.mkdir(parents=True)
    old = ib.CANDIDATE_FIELDS[:15]
    with open(p, "w", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=old)
        w.writeheader()
        w.writerow({k: "x" for k in old} | {"source": "old", "status": "review"})
    ib.save_candidates("ID-BA", [ib.candidate_from_report({"suggested": "Y"}, "ID-BA", None, "new", "d")])
    rows = list(csv.DictReader(open(p)))
    assert [r["source"] for r in rows] == ["old", "new"]
    assert rows[0]["trust"] == "" and rows[1]["area"] == ""


def test_observed_date_month_and_parts_reach_the_candidate(tmp_path, monkeypatch):
    monkeypatch.setattr(ib, "COMMUNITY", tmp_path / "community")
    rep = {"suggested": "Y", "observed_on": "2026-03-09", "observed_hour": 14, "photos": [{"file": "1.jpg", "part": "flower"}, {"file": "2.jpg", "part": "leaves"}, {"file": "3.jpg", "part": "flower"}]}
    row = ib.candidate_from_report(rep, "ID-BA", None, "s", "2026-12-15")
    assert (row["observed_on"], row["observed_month"], row["parts"]) == ("2026-03-09", "03", "flower;leaves")


def test_bad_or_future_dates_are_dropped():
    for bad in ["", "yesterday", "1999-12-31", "2027-01-05", "2026-13-40", None, 20260309]:
        assert tr.observed_on({"observed_on": bad}, "2026-12-15") == ""
    assert tr.observed_on({"observed_on": "2026-12-16"}, "2026-12-15") == "2026-12-16"   # a day of slack for time zones


def test_a_retried_send_is_not_filed_twice():
    led = {"submitters": {}}
    tr.record(led, H, "r1", "pending", "", "d")
    cid = "c" * 32
    assert not tr.seen_client(led, H, cid, "r1")
    tr.note_client(led, H, cid, "r1")
    assert not tr.seen_client(led, H, cid, "r1")      # the same folder read again next week
    assert tr.seen_client(led, H, cid, "r2")          # a second copy of the same send
    assert not tr.seen_client(led, H, "short", "r2")  # no usable client id: nothing to compare
