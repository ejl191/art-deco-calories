#!/usr/bin/env python3
"""Writes the app's list of everyday foods, app/src/main/assets/usda.tsv, from USDA FoodData Central.

Download the JSON files named "Survey Foods (FNDDS)" and "SR Legacy" from
https://fdc.nal.usda.gov/download-datasets, leave them zipped, and run:

    python3 tools/usda.py survey.zip sr_legacy.zip

When two foods share a name, the file given first wins. The data is in the public domain.
"""
import json
import re
import sys
import zipfile
from pathlib import Path

OUTPUT = Path(__file__).resolve().parent.parent / "app/src/main/assets/usda.tsv"

# FoodData Central's nutrient numbers, best first. All are grams except energy (kcal) and sodium (mg).
NUTRIENTS = [
    [1008, 2048, 2047],  # Energy, then energy worked out from the macros
    [1003],  # Protein
    [1005],  # Carbohydrate
    [1004],  # Fat
    [1079],  # Fiber
    [2000, 1063],  # Sugars
    [1258],  # Saturated fat
    [1093],  # Sodium
]
REQUIRED = 4
MOST_PORTIONS = 6

# Not everyday foods, or not sold under these names.
SKIP = re.compile(
    r"\b(infant formula|baby ?food|babyfood|human milk|industrial|usda commodity|not further specified|"
    r"separable lean only|(1/8|1/4|0)\"? ?(inch)? (trim|fat)|trimmed to|alaska native|navajo|shoshone|apache|hopi)\b",
    re.IGNORECASE,
)
VAGUE = re.compile(r"\b(quantity not specified|guideline amount|nfs)\b", re.IGNORECASE)


def tidy(text):
    return re.sub(r"\s+", " ", text.replace("\t", " ").replace("|", "/")).strip(" ,")


def number(value, digits=2):
    return f"{round(value, digits):g}" if value is not None else ""


def portions(food):
    """Labels such as "1 cup, chopped" with their weight in grams."""
    found = {}
    for p in sorted(food.get("foodPortions", []), key=lambda p: p.get("sequenceNumber", 99)):
        grams = p.get("gramWeight")
        label = p.get("portionDescription")
        if not label:
            unit = p.get("measureUnit", {}).get("name", "")
            words = [w for w in ("" if unit == "undetermined" else unit, p.get("modifier", "")) if w]
            label = f"{p.get('amount') or p.get('value') or 1:g} {' '.join(words)}" if words else ""
        label = tidy(label)
        if grams and grams > 0 and label and "=" not in label and not VAGUE.search(label):
            found.setdefault(label, grams)
    return list(found.items())[:MOST_PORTIONS]


def foods(path):
    with zipfile.ZipFile(path) as z:
        name = next(n for n in z.namelist() if n.endswith(".json"))
        with z.open(name) as f:
            data = json.load(f)
    yield from next(v for v in data.values() if isinstance(v, list))


def main(paths):
    rows = {}
    for path in paths:
        read = kept = 0
        for food in foods(path):
            read += 1
            name = tidy(food["description"])
            amounts = {n["nutrient"]["id"]: n.get("amount") for n in food["foodNutrients"] if "nutrient" in n}
            values = [next((amounts[i] for i in ids if amounts.get(i) is not None), None) for ids in NUTRIENTS]
            key = " ".join(sorted(re.findall(r"[a-z0-9%]+", name.lower())))
            if SKIP.search(name) or None in values[:REQUIRED] or key in rows:
                continue
            kept += 1
            sizes = "|".join(f"{label}={number(grams)}" for label, grams in portions(food))
            rows[key] = "\t".join([str(food["fdcId"]), name, *map(number, values), sizes])
        print(f"{path}: kept {kept} of {read}")
    lines = sorted(rows.values(), key=lambda r: r.split("\t")[1].lower())
    header = "# USDA FoodData Central, per 100 g: id, name, kcal, protein, carbs, fat, fiber, sugar, saturated, sodium mg, portions"
    OUTPUT.write_text("\n".join([header, *lines]) + "\n", encoding="utf-8")
    print(f"{OUTPUT}: {len(lines)} foods, {OUTPUT.stat().st_size // 1024} KB")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
