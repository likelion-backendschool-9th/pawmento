-- 지도 테이블 생성 이후 출처 CHECK를 확장한다. 다이어리 단독 이관과 분리한다.
DO $$
BEGIN
  LOCK TABLE diary_location IN SHARE ROW EXCLUSIVE MODE;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_diary_location_auto_source' AND conrelid='diary_location'::regclass) THEN
    ALTER TABLE diary_location DROP CONSTRAINT IF EXISTS diary_location_source_check;
    ALTER TABLE diary_location ADD CONSTRAINT ck_diary_location_auto_source CHECK (source IN ('MANUAL','PHOTO_EXIF'));
  END IF;
  -- 가족 핀 조회는 작성자가 아니라 pet_id부터 영역을 좁힌다.
  CREATE INDEX IF NOT EXISTS ix_diary_location_pet_coordinates
    ON diary_location (pet_id, latitude, longitude);
  -- 같은 이름의 잘못된 인덱스가 있으면 구 인덱스를 지우기 전에 중단한다.
  IF NOT EXISTS (
    SELECT 1 FROM pg_index i
    JOIN pg_class c ON c.oid = i.indexrelid
    JOIN pg_am am ON am.oid = c.relam
    WHERE i.indexrelid = to_regclass('ix_diary_location_pet_coordinates')
      AND am.amname = 'btree'
      AND i.indrelid = 'diary_location'::regclass
      AND i.indisvalid AND i.indisready AND NOT i.indisunique
      AND i.indpred IS NULL AND i.indexprs IS NULL
      AND i.indnatts = 3 AND i.indnkeyatts = 3
      AND pg_get_indexdef(i.indexrelid, 1, true) = 'pet_id'
      AND pg_get_indexdef(i.indexrelid, 2, true) = 'latitude'
      AND pg_get_indexdef(i.indexrelid, 3, true) = 'longitude'
  ) THEN
    RAISE EXCEPTION 'diary_location pin index definition mismatch';
  END IF;
  DROP INDEX IF EXISTS idx_diary_location_pin_lookup;
END $$;
