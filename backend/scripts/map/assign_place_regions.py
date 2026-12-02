"""Build local region assignments from same-version SIG and EMD boundary archives."""

import argparse
import csv
from io import BytesIO
from math import isfinite
from pathlib import Path
from zipfile import ZipFile

import shapefile
from pyproj import CRS, Transformer
from shapely import Point, STRtree
from shapely.geometry import shape


class BoundaryIndex:
    def __init__(self, archive, prefix, code_size):
        with ZipFile(archive) as zipped:
            parts = {Path(entry).suffix.lower(): entry for entry in zipped.namelist()}
            crs = CRS.from_wkt(zipped.read(parts[".prj"]).decode("ascii"))
            encoding = zipped.read(parts[".cst"]).decode("ascii").strip()
            reader = shapefile.Reader(
                shp=BytesIO(zipped.read(parts[".shp"])),
                shx=BytesIO(zipped.read(parts[".shx"])),
                dbf=BytesIO(zipped.read(parts[".dbf"])),
                encoding=encoding,
            )
            self.codes = []
            self.names = {}
            geometries = []
            for record in reader.iterShapeRecords():
                code = str(record.record[f"{prefix}_CD"])
                if len(code) != code_size or not code.isascii() or not code.isdigit():
                    raise ValueError(f"Unexpected {prefix} code: {code}")
                self.codes.append(code)
                name = str(record.record[f"{prefix}_KOR_NM"]).strip()
                if not name:
                    raise ValueError(f"Empty {prefix} name: {code}")
                self.names[code] = name
                geometries.append(shape(record.shape.__geo_interface__))
        if len(set(self.codes)) != len(self.codes):
            raise ValueError(f"Duplicate {prefix} codes")
        self.tree = STRtree(geometries)
        self.project = Transformer.from_crs("EPSG:4326", crs, always_xy=True).transform

    def unique_interior_code(self, longitude, latitude):
        point = Point(*self.project(longitude, latitude))
        hits = self.tree.query(point, predicate="intersects")
        if len(hits) != 1 or not self.tree.geometries[hits[0]].contains(point):
            return ""
        return self.codes[hits[0]]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--districts", type=Path, required=True)
    parser.add_argument("--neighborhoods", type=Path, required=True)
    parser.add_argument("--places", type=Path, required=True, help="CSV with id, latitude and longitude")
    parser.add_argument("--version", required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--province-names", type=Path, help="Same-version official CSV with code,name")
    parser.add_argument("--names-out", type=Path, help="Output CSV for place_region_names")
    args = parser.parse_args()
    if bool(args.province_names) != bool(args.names_out):
        parser.error("--province-names and --names-out must be supplied together")

    districts = BoundaryIndex(args.districts, "SIG", 5)
    neighborhoods = BoundaryIndex(args.neighborhoods, "EMD", 8)
    if not {code[:5] for code in neighborhoods.codes}.issubset(districts.codes):
        raise ValueError("An EMD parent is absent from the district archive")

    names = None
    if args.province_names:
        with args.province_names.open(encoding="utf-8-sig", newline="") as source:
            province_rows = list(csv.DictReader(source))
        province_names = {row["code"].strip(): row["name"].strip() for row in province_rows}
        required_provinces = {code[:2] for code in districts.codes}
        if (len(province_names) != len(province_rows) or set(province_names) != required_provinces
                or not all(province_names.values())):
            raise ValueError("Province names must uniquely cover the same-version district prefixes")
        names = province_names | districts.names | neighborhoods.names

    with args.places.open(encoding="utf-8-sig", newline="") as source:
        rows = list(csv.DictReader(source))
    output = []
    for row in rows:
        lat, lon = float(row["latitude"]), float(row["longitude"])
        if not isfinite(lat) or not isfinite(lon) or abs(lat) > 90 or abs(lon) > 180:
            raise ValueError(f"Invalid coordinates for place {row['id']}")
        district = districts.unique_interior_code(lon, lat)
        neighborhood = neighborhoods.unique_interior_code(lon, lat) if district else ""
        if neighborhood and neighborhood[:5] != district:
            neighborhood = ""
        output.append((args.version, row["id"], lat, lon, district[:2], district, neighborhood))

    with args.out.open("w", encoding="utf-8", newline="") as target:
        writer = csv.writer(target)
        writer.writerow(("boundary_version", "place_id", "latitude", "longitude",
                         "province_code", "district_code", "neighborhood_code"))
        writer.writerows(output)
    if names is not None:
        with args.names_out.open("w", encoding="utf-8", newline="") as target:
            writer = csv.writer(target)
            writer.writerow(("boundary_version", "code", "name"))
            writer.writerows((args.version, code, name) for code, name in sorted(names.items()))
    print(f"districts={len(districts.codes)} neighborhoods={len(neighborhoods.codes)} "
          f"places={len(output)} assigned_district={sum(bool(row[5]) for row in output)} "
          f"assigned_neighborhood={sum(bool(row[6]) for row in output)}")


if __name__ == "__main__":
    main()
