DO $$
BEGIN
  LOCK TABLE media_assets IN SHARE ROW EXCLUSIVE MODE;
  -- 커뮤니티 용도를 더한 v2 제약으로 한 번만 바꾼다. 이후 기동에서는 DDL을 실행하지 않는다 (#361-S8)
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_media_assets_purpose_v2' AND conrelid = 'media_assets'::regclass) THEN
    ALTER TABLE media_assets DROP CONSTRAINT IF EXISTS media_assets_purpose_check;
    ALTER TABLE media_assets DROP CONSTRAINT IF EXISTS ck_media_assets_purpose;
    ALTER TABLE media_assets ADD CONSTRAINT ck_media_assets_purpose_v2
      CHECK (purpose IN ('DIARY_ATTACHMENT', 'QUESTION_ANSWER_ATTACHMENT', 'PET_PROFILE',
        'COMMUNITY_POST_ATTACHMENT'));
  END IF;
  -- 커뮤니티 용도만 반려동물이 없고, 나머지 용도는 반려동물이 꼭 있다 (#361-S9)
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_media_assets_pet' AND conrelid = 'media_assets'::regclass) THEN
    ALTER TABLE media_assets ALTER COLUMN pet_id DROP NOT NULL;
    ALTER TABLE media_assets ADD CONSTRAINT ck_media_assets_pet
      CHECK ((purpose = 'COMMUNITY_POST_ATTACHMENT') = (pet_id IS NULL));
  END IF;
END $$;
