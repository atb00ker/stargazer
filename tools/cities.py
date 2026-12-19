"""Generate the offline city index from a local GeoNames export."""

import argparse
import collections
import io
import unicodedata
import zipfile
from pathlib import Path

OUTPUT = Path(__file__).resolve().parents[1] / "app/src/main/assets/cities.tsv"
ALIASES = {
    "1277333": "Bangalore", "1275339": "Bombay", "1275004": "Calcutta", "1264527": "Madras",
    "1270642": "Gurgaon", "1259425": "Pondicherry", "2867714": "München", "2886242": "Cologne",
    "703448": "Kiev", "1566083": "Saigon", "5128581": "NYC", "2761369": "Wien",
    "3067696": "Praha", "3169070": "Roma", "756135": "Warszawa", "524901": "Moskva",
}


def key(name):
    letters = unicodedata.normalize("NFKD", name.lower())
    return "".join(char for char in letters if char.isalnum())


def labels(path, index):
    with path.open(encoding="utf-8") as source:
        rows = (line.split("\t") for line in source if not line.startswith("#") and line.strip())
        return {row[0]: row[index] for row in rows}


def generate(directory):
    countries = labels(directory / "countryInfo.txt", 4)
    regions = labels(directory / "admin1CodesASCII.txt", 1)
    records = []
    with zipfile.ZipFile(directory / "cities15000.zip") as archive:
        with io.TextIOWrapper(archive.open("cities15000.txt"), encoding="utf-8") as source:
            for line in source:
                fields = line.rstrip("\n").split("\t")
                if fields[7] in ("PPLH", "PPLQ", "PPLW"):
                    continue
                identifier, name, ascii_name = fields[:3]
                latitude, longitude = map(float, fields[4:6])
                if not (-90 <= latitude <= 90 and -180 <= longitude <= 180):
                    raise ValueError(f"Bad coordinates for {identifier}")
                country = countries[fields[8]]
                region = regions.get(fields[8] + "." + fields[10])
                label = ", ".join(part for part in (name, region, country) if part)
                names = [name, ascii_name, ALIASES.get(identifier, "")]
                keys = sorted({key(value) for value in names} - {""})
                if not keys:
                    raise ValueError(f"No search key for {identifier}")
                records.append((-int(fields[14]), identifier, "|".join(keys), label, latitude, longitude))
    counts = collections.Counter(entry[3] for entry in records)
    lines = []
    for _, identifier, keys, label, latitude, longitude in sorted(records):
        if counts[label] > 1:
            label += f" ({latitude:.4f}°, {longitude:.4f}°)"
        lines.append(f"{keys}\t{label}\t{latitude:.4f}\t{longitude:.4f}\n")
    if len({line.split("\t")[1] for line in lines}) != len(records):
        raise ValueError("Duplicate labels after disambiguation")
    OUTPUT.write_bytes("".join(lines).encode("utf-8"))
    print(f"{len(lines)} places, {OUTPUT.stat().st_size} bytes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    generate(parser.parse_args().directory)
