"""브이월드 시·군·구 경계로 이름표 좌표를 갱신한다."""

import argparse
import json
import re
from collections import defaultdict
from pathlib import Path
from statistics import median

from shapely.geometry import Point, shape


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("districts", type=Path)
    parser.add_argument("version")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    if not re.fullmatch(r"[a-zA-Z0-9._-]+", args.version):
        parser.error("Invalid boundary version.")

    districts = {}
    groups = defaultdict(list)
    for feature in json.loads(args.districts.read_bytes())["features"]:
        code = feature["properties"]["sig_cd"]
        if not re.fullmatch(r"[0-9]{5}", code) or code in districts:
            raise ValueError(f"Invalid or duplicate district code: {code}")
        geometry = shape(feature["geometry"])
        if geometry.geom_type == "MultiPolygon":
            geometry = max(geometry.geoms, key=lambda part: part.area)
        point = geometry.representative_point()
        coordinate = round(point.y, 6), round(point.x, 6)
        if not geometry.covers(Point(coordinate[1], coordinate[0])):
            raise ValueError(f"Rounded anchor outside district: {code}")
        districts[code] = coordinate
        groups[code[:2]].append(coordinate)

    if not districts:
        raise ValueError("No district boundaries.")
    provinces = {}
    for code, points in groups.items():
        latitude = median(y for y, _ in points)
        longitude = median(x for _, x in points)
        provinces[code] = min(
            points, key=lambda p: ((p[0] - latitude) ** 2 + ((p[1] - longitude) * .8) ** 2, p),
        )

    source = args.output.read_text(encoding="utf-8")
    start = source.index(">([\n") + len(">([\n")
    end = source.index("\n]);", start)
    entries = "\n".join(
        f'  ["{code}", [{y}, {x}]],' for code, (y, x) in sorted((districts | provinces).items())
    )
    result = source[:start] + entries + source[end:]
    result = re.sub(r"경계 버전 [a-zA-Z0-9._-]+\.", f"경계 버전 {args.version}.", result, count=1)
    args.output.write_bytes(result.encode("utf-8"))


if __name__ == "__main__":
    main()
