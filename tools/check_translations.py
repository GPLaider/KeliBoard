"""Validate KeliBoard's checked-in Android and listing translations offline."""
import re
import sys
from pathlib import Path
from xml.etree import ElementTree

RES = Path("app/src/main/res")
STORE = Path("fastlane/metadata/android")
FORMAT = re.compile(r"%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([sdfoxXcbeE])")


def arguments(text):
    implicit = 0
    result = set()
    for index, kind in FORMAT.findall(text.replace("%%", "")):
        if not index:
            implicit += 1
        result.add((int(index or implicit), kind.lower()))
    return result


def strings(path):
    values = {}
    for entry in ElementTree.parse(path).findall("string"):
        name = entry.attrib["name"]
        if name in values:
            raise ValueError(f"{path}: duplicate {name}")
        values[name] = "".join(entry.itertext())
    return values


def validate():
    defaults = {path.name: strings(path) for path in (RES / "values").glob("strings*.xml")}
    translated = sorted(RES.glob("values-*/strings*.xml"))
    if not defaults or not translated:
        raise ValueError("Run from the KeliBoard repository root")
    errors = []
    for path in translated:
        base = defaults.get(path.name, {})
        for key, value in strings(path).items():
            if key in base and arguments(value) != arguments(base[key]):
                errors.append(f"{path}: {key} expected {sorted(arguments(base[key]))}, got {sorted(arguments(value))}")
    listings = sorted(STORE.glob("*/*.txt"))
    for path in listings:
        if not path.read_text(encoding="utf-8").strip():
            errors.append(f"{path}: empty listing")
    print(f"Checked {len(translated)} Android translation files and {len(listings)} store files")
    if errors:
        sys.exit("\n".join(errors))


if __name__ == "__main__":
    validate()
