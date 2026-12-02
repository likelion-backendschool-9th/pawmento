\set ON_ERROR_STOP on
\if :{?refresh}
\else
\set refresh false
\endif
BEGIN;

CREATE TEMP TABLE region_import_mode (refresh boolean NOT NULL) ON COMMIT DROP;
INSERT INTO region_import_mode VALUES (:'refresh'::boolean);

CREATE TEMP TABLE region_names_import (
  boundary_version varchar(40) NOT NULL,
  code varchar(10) PRIMARY KEY,
  name varchar(100) NOT NULL CHECK (btrim(name) <> '')
) ON COMMIT DROP;

CREATE TEMP TABLE region_assignments_import (
  boundary_version varchar(40) NOT NULL,
  place_id bigint PRIMARY KEY,
  latitude double precision NOT NULL CHECK (latitude BETWEEN -90 AND 90),
  longitude double precision NOT NULL CHECK (longitude BETWEEN -180 AND 180),
  province_code varchar(2),
  district_code varchar(5),
  neighborhood_code varchar(10)
) ON COMMIT DROP;

\copy region_names_import FROM 'region-names.csv' WITH (FORMAT csv, HEADER MATCH)
\copy region_assignments_import FROM 'region-assignments.csv' WITH (FORMAT csv, HEADER MATCH)

-- 검증과 등록 사이에 장소 좌표나 게시 상태가 바뀌지 않도록 한다.
LOCK TABLE places IN SHARE MODE;
LOCK TABLE published_place_boundaries IN SHARE ROW EXCLUSIVE MODE;

DO $$
DECLARE
  version text;
  refreshing boolean;
BEGIN
  SELECT refresh INTO STRICT refreshing FROM region_import_mode;
  SELECT min(boundary_version) INTO version FROM region_names_import;
  IF version IS NULL OR btrim(version) = '' OR
     EXISTS (SELECT FROM region_names_import WHERE boundary_version <> version) OR
     NOT EXISTS (SELECT FROM region_assignments_import) OR
     EXISTS (SELECT FROM region_assignments_import WHERE boundary_version <> version) THEN
    RAISE EXCEPTION '지역명과 장소 매핑에 같은 경계 버전 하나가 필요합니다.';
  END IF;

  IF refreshing AND NOT EXISTS (SELECT FROM published_place_boundaries WHERE boundary_version = version) THEN
    RAISE EXCEPTION '게시되지 않은 경계 버전은 첫 게시부터 실행해 주세요.';
  ELSIF NOT refreshing AND EXISTS (SELECT FROM published_place_boundaries WHERE boundary_version = version) THEN
    RAISE EXCEPTION '이미 게시한 경계 버전입니다. 새 버전을 준비해 주세요.';
  END IF;

  IF refreshing AND EXISTS (
    SELECT FROM region_names_import staged
    FULL JOIN (SELECT code, name FROM place_region_names WHERE boundary_version = version) existing USING (code)
    WHERE staged.name IS DISTINCT FROM existing.name
  ) THEN
    RAISE EXCEPTION '기존 버전의 지역명이 달라졌습니다. 이름 변경은 새 버전으로 게시해 주세요.';
  END IF;

  IF EXISTS (
    SELECT FROM places p FULL JOIN region_assignments_import a ON a.place_id = p.id
    WHERE p.id IS NULL OR a.place_id IS NULL
       OR a.latitude IS DISTINCT FROM p.latitude OR a.longitude IS DISTINCT FROM p.longitude
  ) THEN
    RAISE EXCEPTION '현재 장소와 매핑의 ID 또는 좌표가 다릅니다. 장소 좌표를 다시 추출해 주세요.';
  END IF;

  IF EXISTS (
    SELECT FROM region_assignments_import a
    WHERE (a.district_code IS NULL AND (a.province_code IS NOT NULL OR a.neighborhood_code IS NOT NULL))
       OR (a.province_code IS NOT NULL AND left(a.district_code, 2) <> a.province_code)
       OR (a.neighborhood_code IS NOT NULL AND left(a.neighborhood_code, 5) <> a.district_code)
  ) THEN
    RAISE EXCEPTION '지역 코드의 상위 지역이 일치하지 않습니다.';
  END IF;

  IF EXISTS (
    SELECT FROM region_assignments_import a
    CROSS JOIN LATERAL (VALUES (a.province_code), (a.district_code), (a.neighborhood_code)) AS required(code)
    WHERE required.code IS NOT NULL
      AND NOT EXISTS (SELECT FROM region_names_import n WHERE n.code = required.code)
  ) THEN
    RAISE EXCEPTION '장소 매핑에 공식 이름이 없는 지역 코드가 있습니다.';
  END IF;
END $$;

\if :refresh
DELETE FROM place_region_assignments stored
WHERE stored.boundary_version = (SELECT min(boundary_version) FROM region_names_import)
  AND NOT EXISTS (SELECT FROM region_assignments_import incoming WHERE incoming.place_id = stored.place_id);
\else
INSERT INTO place_region_names (boundary_version, code, name)
SELECT boundary_version, code, name FROM region_names_import;
\endif

INSERT INTO place_region_assignments
  (boundary_version, place_id, latitude, longitude, province_code, district_code, neighborhood_code)
SELECT boundary_version, place_id, latitude, longitude, province_code, district_code, neighborhood_code
FROM region_assignments_import
ON CONFLICT (boundary_version, place_id) DO UPDATE SET
  latitude = EXCLUDED.latitude,
  longitude = EXCLUDED.longitude,
  province_code = EXCLUDED.province_code,
  district_code = EXCLUDED.district_code,
  neighborhood_code = EXCLUDED.neighborhood_code
WHERE (place_region_assignments.latitude, place_region_assignments.longitude, place_region_assignments.province_code,
       place_region_assignments.district_code, place_region_assignments.neighborhood_code)
  IS DISTINCT FROM (EXCLUDED.latitude, EXCLUDED.longitude, EXCLUDED.province_code, EXCLUDED.district_code,
                    EXCLUDED.neighborhood_code);

\if :refresh
\else
INSERT INTO published_place_boundaries (boundary_version)
SELECT DISTINCT boundary_version FROM region_names_import;
\endif

COMMIT;
