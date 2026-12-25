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

SKIP_CATEGORIES = {"Baby Foods", "American Indian/Alaska Native Foods"}
SKIP = re.compile(
    r"\b(infant formula|baby ?food|human milk|milk, human|industrial|usda commodity|as ingredient)\b"
    # Repeats of foods that do say whether fat was added.
    r"|\bNS as to fat$",
    re.IGNORECASE,
)
# "Not further specified" and "not specified as to": what people usually mean when they say no more.
VAGUE = re.compile(r"\bNFS\b|\bNS as to [^,;]*")
# The app measures in ounces and grams itself. The rest are not amounts of food anyone would choose.
UNHELPFUL = re.compile(r"^(oz|lb|ml|milliliter)\b|cubic inch|yield|with ice|\(NFS\)|guideline amount|snack-size|crust not eaten", re.IGNORECASE)
USUAL = "quantity not specified"


def tidy(text):
    return re.sub(r"\s+(?=[\s,])", "", re.sub(r"\s", " ", text).replace("\t", " ").replace("|", "/").replace("=", " ")).strip(" ,")


def number(value, digits=2):
    return f"{round(value, digits):g}" if value is not None else ""


def rename(name):
    """Says "typical" where USDA says a detail was not specified."""
    name = name.replace("fat added, NS as to fat type", "fat added")
    if VAGUE.search(name):
        name = VAGUE.sub("typical", name, count=1)
        name = VAGUE.sub("", name)
        name = re.sub(r"(,\s*)+", ", ", re.sub(r"(?<![,;]) typical", ", typical", name))
    return tidy(name)


def key(name):
    """The same for names that differ only in order, case or plurals."""
    return " ".join(sorted(re.sub(r"(?<=\w\w)(es|s)$", "", w) for w in re.findall(r"[a-z0-9%]+", name.lower())))


def portions(food):
    """Household measures and the weight of one, in grams, with the usual one first."""
    found = {}
    usual = None
    for p in sorted(food.get("foodPortions", []), key=lambda p: p.get("sequenceNumber", 99)):
        grams = p.get("gramWeight") or 0
        label = p.get("portionDescription")
        count = p.get("amount") or p.get("value") or 1
        if label:
            if label.lower() == USUAL:
                usual = grams
                continue
            m = re.match(r"(\d+)(?:/(\d+))? (?!fl oz)(.+)", label)
            count, label = (int(m[1]) / int(m[2] or 1), m[3]) if m else (1, re.sub("^1 ", "", label))
        else:
            unit = p.get("measureUnit", {}).get("name", "")
            label = " ".join(w for w in ("" if unit == "undetermined" else unit, p.get("modifier", "")) if w)
        label = tidy(re.sub(r" \(no ice\)|, NS as to [^,;]*|, NFS\b|, any size|\bNLEA (?=serving)", "", label, flags=re.IGNORECASE))
        if grams <= 0 or count <= 0 or not label:
            continue
        if re.match(r"(NLEA )?serving\b", label) or (UNHELPFUL.search(label) and count > 1 and not usual):
            usual = usual or grams  # A serving, or a customary weight such as 3 oz.
        elif not UNHELPFUL.search(label):
            found.setdefault(label, grams / count)
    if usual:
        first = next((label for label, grams in found.items() if abs(grams - usual) <= usual * 0.03), None)
        if not first:
            first = f"serving ({usual:.0f} g)"
            found[first] = usual
    else:
        first = next((label for label in found if re.search(r"\b(medium|regular)\b", label)), None)
    # A stable sort, so the rest keep USDA's order. Fluid ounces are small, so they come after cups and cans.
    return sorted(found.items(), key=lambda p: (p[0] != first, p[0].startswith("fl oz")))[:MOST_PORTIONS]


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
            name = rename(food["description"])
            amounts = {n["nutrient"]["id"]: n.get("amount") for n in food["foodNutrients"] if "nutrient" in n}
            values = [next((amounts[i] for i in ids if amounts.get(i) is not None), None) for ids in NUTRIENTS]
            category = food.get("foodCategory", {}).get("description")
            if category in SKIP_CATEGORIES or SKIP.search(food["description"]) or None in values[:REQUIRED] or key(name) in rows:
                continue
            kept += 1
            sizes = "|".join(f"{label}={number(grams)}" for label, grams in portions(food))
            rows[key(name)] = "\t".join([str(food["fdcId"]), name, *map(number, values), sizes])
        print(f"{path}: kept {kept} of {read}")
    lines = sorted(rows.values(), key=lambda r: r.split("\t")[1].lower())
    header = "# USDA FoodData Central, per 100 g: id, name, kcal, protein, carbs, fat, fiber, sugar, saturated, sodium mg, portions"
    OUTPUT.write_text("\n".join([header, *lines]) + "\n", encoding="utf-8")
    print(f"{OUTPUT}: {len(lines)} foods, {OUTPUT.stat().st_size // 1024} KB")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
