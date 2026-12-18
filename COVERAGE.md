# Coverage

_Updated 2026-12-13 — maintained by the weekly data bot._

## Species safety entries
**149 species** (all *not yet expert reviewed*)

| Toxicity | Species |
|---|---|
| deadly | 39 |
| serious | 34 |
| mild | 29 |
| none | 47 |
| psychoactive (flag) | 11 |

| Group | Species |
|---|---|
| Plants & mixed | 111 |
| Fungi | 38 |

## One-liners and group rules
- **45,459 one-liner entries** in `content/quick/` (2,537 unique hand-written species, the rest auto-generated from open datasets)
- **146 genus/family rules** (`content/group_rules.yaml` + `content/auto_group_rules.yaml`)

## Region data
**54,978 species** in `data/regions/` (3 regions so far)

| Region | Species | Full entry | One-liner | Genus/family rule only | No info | Status |
|---|---|---|---|---|---|---|
| ID-BA Bali | 4,386 | 47 | 2,729 | 118 | 1,492 | Ticked — top 1,000 all covered |
| ID Indonesia | 36,394 | 64 | 6,969 | 2,288 | 27,073 | Ticked — top 2,950 most-observed all have species-level safety info (topped up 2026-12-06) |
| PH Philippines | 14,198 | 56 | 4,355 | 625 | 9,162 | Ticked 2026-12-13 — top 2,108 most-observed all have species-level safety info |

Indonesia: 9,805 species from GBIF records (7,918 plants, 1,887 fungi) plus 26,589 plant species from Kew's WCVP checklist that have no GBIF record in the country. Wikipedia descriptions for Indonesia are still to come (the step ran past the job time limit).

Philippines: 8,570 species from GBIF records (5,976 plants, 2,594 fungi) plus 5,628 plant species from Kew's WCVP checklist with no GBIF record in the country; 4,208 have a Wikipedia description.

## Regions
**69 regions** defined (packs are built per region by the pipeline)

Bali photos, pack `2026111202`: **1,380** of **4,383** species. A weekly batch (REGION_QUEUE.md) is adding the rest; the first batch in git covers 35 more safety species and is not on phones until the pack is published again.

| Continent | Regions |
|---|---|
| Africa | 8 |
| Asia | 22 |
| Europe | 20 |
| North & Central America | 7 |
| Oceania | 5 |
| South America | 6 |
| World | 1 |
