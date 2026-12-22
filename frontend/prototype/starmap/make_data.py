"""Builds data.js from the slimmed starmap tables, the localisation and the amenity records."""

import json
import math
import pathlib
import re
import sys

BODY_LIMIT = 1e8
SURFACE_LIMIT = 100_000
SYSTEMS = {"stanton": "Stanton", "pyro": "Pyro", "nyx": "Nyx"}


def text_key(value: str | None) -> str:
    """Returns the localisation key of a catalogue text such as ``text:9:@Stanton3``."""
    return re.sub(r"^text:\d+:@", "", value or "").lower()


def kind(type_name: str, icon: str, name: str) -> str:
    """Returns the map kind decided in the shown-objects ticket."""
    if type_name in ("Star", "Planet", "Moon"):
        return type_name.lower()
    if type_name == "LagrangePoint":
        return "lagrange"
    if icon == "LandingZone":
        return "landing"
    if name.endswith("Gateway"):
        return "gateway"
    if icon == "Station":
        return "station"
    if type_name.startswith("Outpost"):
        return "outpost"
    if type_name.startswith("Asteroid"):
        return "asteroid"
    if type_name.startswith("Manmade"):
        return "installation"
    return "special"


def main(slim: str, loc: str, amenities: str, out: str) -> None:
    """Writes the visible objects with their nearest body as one JavaScript constant."""
    raw = json.loads(pathlib.Path(loc).read_text(encoding="utf-8"))
    rows = raw if isinstance(raw, list) else raw.get("keys", raw.get("entries", raw))
    texts = {}
    for row in rows if isinstance(rows, list) else rows.items():
        key, value = (row["key"], row.get("texts", row)) if isinstance(row, dict) else row
        texts[key.lower()] = value["en"] if isinstance(value, dict) and "en" in value else value
    names = {}
    for file in pathlib.Path(amenities).rglob("*.xml"):
        head = file.read_text(encoding="utf-8")
        guid = re.search(r'guid="([^"]+)"', head)[1]
        label = re.search(r' name="([^"]+)"', head)
        if label:
            names[guid] = label[1]
    data = json.loads(pathlib.Path(slim).read_text(encoding="utf-8"))
    types = {t["guid"]: t["name"] for t in data["starmapTypes"]}
    placed = {p["objectGuid"]: p for p in data["starmapPlacements"]}
    objects = []
    for row in data["starmapObjects"]:
        place = placed[row["guid"]]
        if row.get("hideInStarmap") or not place.get("position"):
            continue
        label = str(texts.get(text_key(row["name"]), row["className"])).strip()
        radius = ((row.get("quantumTravelData") or {}).get("obstructionRadius") or {}).get(
            "finite", 0
        )
        objects.append(
            {
                "id": row["guid"][:8],
                "n": label,
                "s": place["system"],
                "k": kind(types[row["type"]["guid"]], row.get("navIcon", ""), label),
                "p": [round(c) for c in place["position"]],
                "r": round(radius),
                "e": sorted(
                    {names[a["guid"]] for a in row.get("amenities", []) if a.get("guid") in names}
                ),
            }
        )
    bodies = [o for o in objects if o["k"] in ("planet", "moon")]
    for obj in objects:
        if obj["k"] not in ("planet", "moon", "star"):
            obj.pop("r")
        if not obj["e"]:
            obj.pop("e")
        near = [
            (math.dist(obj["p"], b["p"]), b) for b in bodies if b["s"] == obj["s"] and b is not obj
        ]
        if obj["k"] == "moon":
            planets = [(d, b) for d, b in near if b["k"] == "planet"]
            obj["b"] = min(planets, key=lambda x: x[0])[1]["id"]
        elif obj["k"] not in ("star", "planet") and near:
            dist, body = min(near, key=lambda x: x[0])
            if dist <= BODY_LIMIT:
                obj["b"] = body["id"]
                if dist - body["r"] < SURFACE_LIMIT:
                    obj["g"] = 1
    lines = ",\n".join(json.dumps(o, ensure_ascii=False, separators=(",", ":")) for o in objects)
    pathlib.Path(out).write_text(f"const DATA = [\n{lines}\n];\n", encoding="utf-8", newline="\n")
    counts = {}
    for obj in objects:
        counts[obj["k"]] = counts.get(obj["k"], 0) + 1
    print(len(objects), counts)
    for b in bodies:
        own = [o for o in objects if o.get("b") == b["id"] and o["k"] != "moon"]
        print(b["s"], b["k"], b["n"], b["id"], len(own), sum(1 for o in own if o.get("g")))
    print({a for o in objects for a in o.get("e", [])})
    print([o["n"] for o in objects if o["k"] in ("gateway", "landing", "station")])


if __name__ == "__main__":
    main(*sys.argv[1:5])
