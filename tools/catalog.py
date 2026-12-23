"""Rebuild Stargazer's field guide or verify checked-in files without network access."""

import argparse
import csv
import hashlib
import json
import math
import tempfile
import urllib.request
import zlib
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
ASSETS = TOOLS.parent / "app/src/main/assets"
INPUTS = {
    "hyg.csv": (
        "astronexus/HYG-Database/c7f7f883fe678cc7680169a50ccd7dcc49b060ce/hyg/CURRENT/hygdata_v41.csv",
        "d9f69fd86bbf90a4e4d52b4c5c53eacfa6dfc0bfdef85bfd94f095e0bebe4ebd",
    ),
    "modern.json": (
        "Stellarium/stellarium/c13f4e136ecb612c7ba4ecf06a7f57fa1c6d50bf/skycultures/modern/index.json",
        "a988b8b0062f86bcc09726f8f09d492300dec44ba0a968908dc7ae59494c93ec",
    ),
}
ENGLISH = {
    "And": "Chained Princess", "Boo": "Herdsman", "Cap": "Sea Goat",
    "Cas": "Queen", "Cep": "King", "Com": "Berenice’s Hair", "Eri": "River",
    "Her": "Hero", "Ind": "Indian", "Ori": "Hunter", "Peg": "Winged Horse",
    "Per": "Hero Perseus", "Phe": "Phoenix", "Pyx": "Mariner’s Compass",
}
GENITIVES = dict(pair.split(":") for pair in (
    "And:Andromedae Ant:Antliae Aps:Apodis Aqr:Aquarii Aql:Aquilae Ara:Arae Ari:Arietis Aur:Aurigae "
    "Boo:Boötis Cae:Caeli Cam:Camelopardalis Cnc:Cancri CVn:Canum_Venaticorum CMa:Canis_Majoris "
    "CMi:Canis_Minoris Cap:Capricorni Car:Carinae Cas:Cassiopeiae Cen:Centauri Cep:Cephei Cet:Ceti "
    "Cha:Chamaeleontis Cir:Circini Col:Columbae Com:Comae_Berenices CrA:Coronae_Australis "
    "CrB:Coronae_Borealis Crv:Corvi Crt:Crateris Cru:Crucis Cyg:Cygni Del:Delphini Dor:Doradus "
    "Dra:Draconis Equ:Equulei Eri:Eridani For:Fornacis Gem:Geminorum Gru:Gruis Her:Herculis "
    "Hor:Horologii Hya:Hydrae Hyi:Hydri Ind:Indi Lac:Lacertae Leo:Leonis LMi:Leonis_Minoris "
    "Lep:Leporis Lib:Librae Lup:Lupi Lyn:Lyncis Lyr:Lyrae Men:Mensae Mic:Microscopii Mon:Monocerotis "
    "Mus:Muscae Nor:Normae Oct:Octantis Oph:Ophiuchi Ori:Orionis Pav:Pavonis Peg:Pegasi Per:Persei "
    "Phe:Phoenicis Pic:Pictoris Psc:Piscium PsA:Piscis_Austrini Pup:Puppis Pyx:Pyxidis Ret:Reticuli "
    "Sge:Sagittae Sgr:Sagittarii Sco:Scorpii Scl:Sculptoris Sct:Scuti Ser:Serpentis Sex:Sextantis "
    "Tau:Tauri Tel:Telescopii Tri:Trianguli TrA:Trianguli_Australis Tuc:Tucanae UMa:Ursae_Majoris "
    "UMi:Ursae_Minoris Vel:Velorum Vir:Virginis Vol:Volantis Vul:Vulpeculae").replace("_", "\xa0").split(" "))
GREEK = dict(zip("Alp Bet Gam Del Eps Zet Eta The Iot Kap Lam Mu Nu Xi Omi Pi Rho Sig Tau Ups Phi Chi Psi Ome".split(), zip(
    "Alpha Beta Gamma Delta Epsilon Zeta Eta Theta Iota Kappa Lambda Mu Nu Xi Omicron Pi Rho Sigma Tau Upsilon "
    "Phi Chi Psi Omega".split(), "αβγδεζηθικλμνξοπρστυφχψω")))
# Everyday names that a reader may look for. They only help the search.
STAR_ALIASES = {
    "Polaris": ["North Star", "Pole Star"], "Sirius": ["Dog Star"],
    "Algol": ["Demon Star"], "Arcturus": ["Spring Triangle"], "Spica": ["Spring Triangle"], "Denebola": ["Spring Triangle"],
    "Vega": ["Summer Triangle"], "Deneb": ["Summer Triangle"], "Altair": ["Summer Triangle"],
    "Betelgeuse": ["Winter Triangle"], "Procyon": ["Winter Triangle"],
}
FIGURE_ALIASES = {
    "UMa": ["Big Dipper", "The Plough"], "UMi": ["Little Dipper"], "Cyg": ["Northern Cross"],
    "Ori": ["Orion’s Belt"], "Tau": ["Pleiades", "Seven Sisters", "Hyades"], "Sgr": ["Teapot"],
    "Peg": ["Great Square"], "Leo": ["Sickle"], "Her": ["Keystone"], "Aqr": ["Water Jar"],
    "Psc": ["Circlet"], "Aur": ["The Kids"], "Vel": ["False Cross", "Argo Navis"],
    "Car": ["False Cross", "Argo Navis"], "Pup": ["Argo Navis"], "Cen": ["Southern Pointers"],
}
TIPS = {
    "Sirius": "Follow Orion’s Belt southeast. Low in the sky, Sirius can flash several colors as its light passes through turbulent air.",
    "Canopus": "Look well south of Sirius. From the northern tropics, choose a clear horizon and catch it at its highest.",
    "Arcturus": "Follow the curve of the Big Dipper’s handle to this orange point, then continue to Spica.",
    "Rigil Kentaurus": "Your eyes blend this point and Toliman into one. Follow their line through Hadar toward the Southern Cross.",
    "Toliman": "Look beside Rigil Kentaurus in the guide. To the eye they blend into the bright pointer farther from the Southern Cross.",
    "Vega": "Use this brilliant corner of the Summer Triangle to find the small parallelogram of Lyra.",
    "Capella": "Find the little triangle of the Kids near this golden beacon. Try comparing its hue with Aldebaran.",
    "Rigel": "Look diagonally across Orion’s Belt to reddish Betelgeuse and compare its color with Rigel’s blue-white light.",
    "Betelgeuse": "Compare its warm red light with blue-white Rigel across Orion’s Belt. Betelgeuse varies, so check again another month.",
    "Procyon": "Join this light to Sirius and Betelgeuse to make the Winter Triangle.",
    "Achernar": "Look well south of Orion to find the brilliant far end of the winding river Eridanus.",
    "Hadar": "Follow the line from Alpha Centauri through Hadar to find the Southern Cross.",
    "Altair": "Look for two fainter points flanking Altair. The brighter one is Tarazed.",
    "Acrux": "Follow the long axis of the Southern Cross from red Gacrux past blue-white Acrux toward the pole.",
    "Aldebaran": "Find the orange eye in the V of Taurus. Its apparent place in the Hyades is a foreground alignment.",
    "Spica": "Extend the arc of the Big Dipper’s handle past orange Arcturus to this blue-white light.",
    "Antares": "Use its red glow to find the heart of the Scorpion. Trace the tail southward from here.",
    "Pollux": "Compare its golden light with paler Castor nearby, the other head of Gemini.",
    "Fomalhaut": "Look for a lone bright star south of the water jar of Aquarius.",
    "Mimosa": "Locate it on the short arm of the Southern Cross and compare its color with Gacrux.",
    "Deneb": "Follow the long axis of the Northern Cross from Deneb through Sadr toward Albireo.",
    "Regulus": "Start at this point and follow the backward question mark outlining the Lion’s head.",
    "Adhara": "Look south of Sirius, then compare Adhara with nearby Wezen.",
    "Polaris": "Follow the outer bowl of the Big Dipper from Merak through Dubhe about five times their separation.",
}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def fetch(directory):
    for name, (url, digest) in INPUTS.items():
        with urllib.request.urlopen("https://raw.githubusercontent.com/" + url, timeout=60) as source:
            data = source.read(40_000_000)
        require(hashlib.sha256(data).hexdigest() == digest, f"Unexpected input for {name}")
        (directory / name).write_bytes(data)


def separation(first, second):
    delta = math.radians(first[2] - second[2])
    left, right = math.radians(first[3]), math.radians(second[3])
    cosine = math.sin(left) * math.sin(right) + math.cos(left) * math.cos(right) * math.cos(delta)
    return math.degrees(math.acos(min(1, max(-1, cosine))))


def profile(row):
    magnitude = float(row["mag"])
    if magnitude <= 1.5:
        brightness = "Among the brightest stars in the sky."
    elif magnitude <= 2.5:
        brightness = "Bright enough to stand out even in many towns."
    elif magnitude <= 4:
        brightness = "Moderately bright, but easily lost in urban glare."
    elif magnitude <= 5.5:
        brightness = "Faint. Try a dark site away from streetlights."
    else:
        brightness = "Very faint. Binoculars may be needed even under dark skies."
    distance = float(row["dist"])
    if distance >= 100_000:
        measurement = f"The catalog reports spectral type {row['spect']} but no dependable distance."
    elif distance > 100:
        measurement = f"The catalog suggests roughly {round(distance * 3.262, -1):,.0f} light-years. Distant estimates can be uncertain."
    else:
        years = distance * 3.262
        measurement = f"About {round(years, 1) if years < 10 else round(years)} light-years away."
    tip = TIPS.get(row["proper"], "")
    return " ".join(filter(None, [tip, brightness, f"Apparent magnitude {magnitude:.2f}.", measurement]))


def designations(row):
    """The designation to show, then every other form that the search should find."""
    code = row["con"]
    genitive = GENITIVES[code]
    shown, forms = [], []
    if row["bayer"]:
        letter, _, index = row["bayer"].partition("-")
        name, symbol = GREEK[letter]
        index = index.translate(str.maketrans("123456789", "¹²³⁴⁵⁶⁷⁸⁹"))
        shown.append(f"{name}{index} {genitive}")
        for number in dict.fromkeys([index, ""]):
            forms += [f"{name}{number} {genitive}", f"{name}{number} {code}",
                      f"{symbol}{number} {genitive}", f"{symbol}{number} {code}"]
    if row["flam"]:
        shown.append(f"{row['flam']} {genitive}")
        forms += [shown[-1], f"{row['flam']} {code}"]
    forms += STAR_ALIASES.get(row["proper"], [])
    return (shown or [""])[0], [form for form in forms if form not in shown[:1]]


def read_stars(path, endpoints):
    stars = {}
    with path.open(encoding="utf-8") as source:
        for row in csv.DictReader(source):
            if not row["hip"]:
                continue
            hip = int(row["hip"])
            magnitude = float(row["mag"])
            if magnitude > 4.5 and hip not in endpoints:
                continue
            require(hip not in stars, f"Duplicate HIP {hip}")
            designation, aliases = designations(row)
            name = row["proper"] or designation or f"HIP {hip}"
            stars[hip] = (hip, name, round(float(row["ra"]) * 15, 6), float(row["dec"]),
                          magnitude, row["con"], profile(row), designation, " / ".join(aliases))
    by_constellation = {}
    for star in stars.values():
        by_constellation.setdefault(star[5], []).append(star)
    for hip, star in stars.items():
        if star[1] in TIPS:
            continue
        others = (other for other in by_constellation[star[5]] if other[0] != hip)
        reference = min(others, key=lambda other: (other[4], other[0]))
        angle = separation(star, reference)
        spacing = f"{angle:.1f}°" if angle >= 0.1 else "less than 0.1°"
        guidance = f"Look {spacing} from {reference[1]} on the sky."
        stars[hip] = (*star[:6], f"{star[6]} {guidance}", *star[7:])
    return stars


def observing_window(star):
    # At 21:00 mean solar time the meridian is about nine hours ahead of the Sun.
    months = "January February March April May June July August September October November December".split()
    month = months[round((star[2] / 15 - 4.7) / 2) % 12]
    latitude = round(star[3])
    direction = f"{abs(latitude)}° {'N' if latitude > 0 else 'S'}" if latitude else "the equator"
    limits = []
    for site in (40, 0, -40):
        altitude = round(90 - abs(site - star[3]))
        label = {40: "40° N", 0: "the equator", -40: "40° S"}[site]
        height = f"{altitude}° high" if altitude > 0 else "below the horizon" if altitude < 0 else "on the horizon"
        limits.append(f"{height} at {label}")
    return (f"Around 9 pm local solar time in {month}, {star[1]} is near its highest point. "
            f"It passes overhead near {direction}. At its peak it is {', '.join(limits[:-1])} and {limits[-1]}.")


def serialize(rows):
    return "".join("\t".join(map(str, row)) + "\n" for row in rows).encode()


def generate(directory):
    figures = json.loads((directory / "modern.json").read_text(encoding="utf-8"))["constellations"]
    endpoints = {hip for figure in figures for line in figure["lines"] for hip in line}
    stars = read_stars(directory / "hyg.csv", endpoints)
    notes = {}
    for line in (TOOLS / "observations.txt").read_text(encoding="utf-8").splitlines():
        code, left, right, text = line.split(" ", 3)
        require(code not in notes, f"Duplicate note {code}")
        notes[code] = (left + " " + right, text)
    require(len(notes) == 88, "Expected one note per constellation")
    constellations = []
    for figure in figures:
        code = figure["id"].split()[-1]
        names = figure["common_name"]
        related, note = notes[code]
        edges = [(first, second) for line in figure["lines"] for first, second in zip(line, line[1:])]
        members = {hip for edge in edges for hip in edge if stars[hip][5] == code}
        notable = sorted(members, key=lambda hip: (stars[hip][4], hip))[:3]
        first, second = [stars[hip] for hip in notable[:2]]
        angle = separation(first, second)
        scale = (f"On the chart, {first[1]} and {second[1]} are {angle:.1f}° apart. "
                 "For scale, a fist at arm’s length spans roughly 10°.")
        article = r"\n\n".join([note, scale, observing_window(first)])
        constellations.append((code, names["native"], ENGLISH.get(code, names["english"]),
                               " ".join(f"{start}-{end}" for start, end in edges),
                               article, " ".join(map(str, notable)), related, " / ".join(FIGURE_ALIASES.get(code, []))))
    return {"stars.tsv": serialize(sorted(stars.values())), "constellations.tsv": serialize(sorted(constellations))}


def validate(files):
    stars = {}
    for line in files["stars.tsv"].decode().splitlines():
        hip, name, ascension, declination, magnitude, code, story, designation, aliases = line.split("\t")
        require(int(hip) > 0 and hip not in stars and name and len(story) > 40, line)
        require(0 <= float(ascension) < 360 and -90 <= float(declination) <= 90, line)
        require(-2 < float(magnitude) < 12, line)
        require(not name.startswith("HIP ") or (name == f"HIP {hip}" and not designation), line)
        stars[hip] = (name, float(ascension), float(declination), float(magnitude), code)
    require(len(stars) == len({star[0] for star in stars.values()}), "Duplicate display names")
    require(stars["32349"] == ("Sirius", 101.287215, -16.716116, -1.44, "CMa"), stars["32349"])
    require(stars["60718"][0] == "Acrux" and stars["60718"][2] < -63, "Check Crux")
    figures = [line.split("\t") for line in files["constellations.tsv"].decode().splitlines()]
    codes = {row[0] for row in figures}
    require(len(figures) == len(codes) == len({row[1] for row in figures}) == 88, "Check figure IDs")
    require(len({row[4].split(r"\n")[0] for row in figures}) == 88, "Duplicate article")
    endpoints = set()
    edge_count = 0
    for code, latin, english, diagram, article, notable, related, _ in figures:
        require(latin and english and len(article) > 300 and "local solar time" in article, code)
        require(len(set(related.split()) & (codes - {code})) == 2, related)
        members = set()
        for pair in diagram.split():
            start, end = pair.split("-")
            require(start != end and start in stars and end in stars, pair)
            members.update([start, end])
            edge_count += 1
        endpoints.update(members)
        if code == "Ser":
            connected = {"77070"}
            for _ in members:
                for pair in diagram.split():
                    edge = set(pair.split("-"))
                    if edge & connected:
                        connected.update(edge)
            require(connected < members and "89962" not in connected, "Serpens needs separate halves")
        require(len(set(notable.split())) >= 2, code)
        for hip in notable.split():
            require(hip in members and stars[hip][-1] == code, hip)
    for hip, star in stars.items():
        require(star[-1] in codes and (star[3] <= 4.5 or hip in endpoints), hip)
    require(len(stars) == 1025 and len(endpoints) == 711, "Unexpected catalog coverage")
    print(f"{len(stars)} stars, {len(figures)} figures, {edge_count} edges, {len(endpoints)} endpoints")
    for name, data in files.items():
        print(f"{name}: {len(data)} bytes, {len(zlib.compress(data, 9))} compressed")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rebuild", action="store_true", help="fetch verified inputs and regenerate")
    options = parser.parse_args()
    if options.rebuild:
        with tempfile.TemporaryDirectory() as directory:
            fetch(Path(directory))
            files = generate(Path(directory))
    else:
        files = {name: (ASSETS / name).read_bytes() for name in ("stars.tsv", "constellations.tsv")}
    for name in ("credits.txt", "CC-BY-SA-4.0.txt"):
        files[name] = (ASSETS / name).read_bytes()
    validate(files)
    manifest = TOOLS / "catalog.sha256"
    checks = "".join(f"{hashlib.sha256(data).hexdigest()}  {name}\n" for name, data in files.items())
    if options.rebuild:
        for name in ("stars.tsv", "constellations.tsv"):
            (ASSETS / name).write_bytes(files[name])
        manifest.write_text(checks, encoding="ascii")
    else:
        require(checks == manifest.read_text(encoding="ascii"), "Catalog has changed. Review and regenerate.")


if __name__ == "__main__":
    main()
