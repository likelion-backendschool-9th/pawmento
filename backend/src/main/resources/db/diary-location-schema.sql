-- 지도 테이블 생성 이후 출처 CHECK를 확장한다. 다이어리 단독 이관과 분리한다.
DO $$
BEGIN
  LOCK TABLE diary_location IN SHARE ROW EXCLUSIVE MODE;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_diary_location_auto_source' AND conrelid='diary_location'::regclass) THEN
    ALTER TABLE diary_location DROP CONSTRAINT IF EXISTS diary_location_source_check;
    ALTER TABLE diary_location ADD CONSTRAINT ck_diary_location_auto_source CHECK (source IN ('MANUAL','PHOTO_EXIF'));
  END IF;
END $$;
