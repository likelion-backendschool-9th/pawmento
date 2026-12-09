DO $$
BEGIN
  LOCK TABLE media_assets IN SHARE ROW EXCLUSIVE MODE;
  -- ddl-auto가 열을 먼저 더한다. 열 설명이 없을 때만 한 번 붙이고 이후 기동에서는 DDL을 실행하지 않는다.
  IF NOT EXISTS (SELECT 1 FROM pg_attribute WHERE attrelid = 'media_assets'::regclass
      AND attname = 'files_retained_at' AND NOT attisdropped
      AND col_description(attrelid, attnum) IS NOT NULL) THEN
    ALTER TABLE media_assets ADD COLUMN IF NOT EXISTS files_retained_at timestamp(6) with time zone;
    COMMENT ON COLUMN media_assets.files_retained_at IS '상태는 삭제됐지만 파일은 신고 증거로 남겨 둔 시각이다.';
  END IF;
  -- 커뮤니티 용도를 더한 v2 제약으로 한 번만 바꾼다. 이후 기동에서는 DDL을 실행하지 않는다 (#361-S8)
  -- v3로 바꾼 뒤에는 v2를 다시 만들지 않는다 (고침 #1116)
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname IN ('ck_media_assets_purpose_v2', 'ck_media_assets_purpose_v3')
        AND conrelid = 'media_assets'::regclass) THEN
    ALTER TABLE media_assets DROP CONSTRAINT IF EXISTS media_assets_purpose_check;
    ALTER TABLE media_assets DROP CONSTRAINT IF EXISTS ck_media_assets_purpose;
    ALTER TABLE media_assets ADD CONSTRAINT ck_media_assets_purpose_v2
      CHECK (purpose IN ('DIARY_ATTACHMENT', 'QUESTION_ANSWER_ATTACHMENT', 'PET_PROFILE',
        'COMMUNITY_POST_ATTACHMENT'));
  END IF;
  -- 등록 전 프로필 사진은 저장할 반려동물이 생길 때까지 pet_id가 비어 있다 (#627-S2).
  -- v3로 바꾼 뒤에는 v2를 다시 만들지 않는다 (고침 #1116)
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname IN ('ck_media_assets_pet_v2', 'ck_media_assets_pet_v3')
        AND conrelid = 'media_assets'::regclass) THEN
    ALTER TABLE media_assets ALTER COLUMN pet_id DROP NOT NULL;
    ALTER TABLE media_assets DROP CONSTRAINT IF EXISTS ck_media_assets_pet;
    ALTER TABLE media_assets ADD CONSTRAINT ck_media_assets_pet_v2 CHECK (
      purpose = 'PET_PROFILE'
      OR (purpose = 'COMMUNITY_POST_ATTACHMENT' AND pet_id IS NULL)
      OR (purpose IN ('DIARY_ATTACHMENT', 'QUESTION_ANSWER_ATTACHMENT') AND pet_id IS NOT NULL)
    );
  END IF;
  -- 회원 프로필 사진 용도를 더한 v3 제약으로 한 번만 바꾼다. 반려동물에 묶지 않아 pet_id가 없다 (#1096)
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_media_assets_purpose_v3' AND conrelid = 'media_assets'::regclass) THEN
    ALTER TABLE media_assets DROP CONSTRAINT IF EXISTS media_assets_purpose_check;
    ALTER TABLE media_assets DROP CONSTRAINT IF EXISTS ck_media_assets_purpose_v2;
    ALTER TABLE media_assets ADD CONSTRAINT ck_media_assets_purpose_v3
      CHECK (purpose IN ('DIARY_ATTACHMENT', 'QUESTION_ANSWER_ATTACHMENT', 'PET_PROFILE',
        'COMMUNITY_POST_ATTACHMENT', 'MEMBER_PROFILE'));
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_media_assets_pet_v3' AND conrelid = 'media_assets'::regclass) THEN
    ALTER TABLE media_assets DROP CONSTRAINT IF EXISTS ck_media_assets_pet_v2;
    ALTER TABLE media_assets ADD CONSTRAINT ck_media_assets_pet_v3 CHECK (
      purpose = 'PET_PROFILE'
      OR (purpose IN ('COMMUNITY_POST_ATTACHMENT', 'MEMBER_PROFILE') AND pet_id IS NULL)
      OR (purpose IN ('DIARY_ATTACHMENT', 'QUESTION_ANSWER_ATTACHMENT') AND pet_id IS NOT NULL)
    );
  END IF;
  -- #1116 전에 재기동해서 v2가 v3와 함께 되살아난 DB를 고친다. v2가 남아 있을 때만 DDL을 실행한다
  IF EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_media_assets_purpose_v2' AND conrelid = 'media_assets'::regclass) THEN
    ALTER TABLE media_assets DROP CONSTRAINT ck_media_assets_purpose_v2;
  END IF;
  IF EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_media_assets_pet_v2' AND conrelid = 'media_assets'::regclass) THEN
    ALTER TABLE media_assets DROP CONSTRAINT ck_media_assets_pet_v2;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_media_assets_registration_upload' AND conrelid = 'media_assets'::regclass) THEN
    ALTER TABLE media_assets ADD COLUMN IF NOT EXISTS registration_upload boolean NOT NULL DEFAULT false;
    UPDATE media_assets SET registration_upload = true
      WHERE purpose = 'PET_PROFILE' AND pet_id IS NULL;
    ALTER TABLE media_assets ADD CONSTRAINT ck_media_assets_registration_upload CHECK (
      (NOT registration_upload OR purpose = 'PET_PROFILE')
      AND (purpose <> 'PET_PROFILE' OR pet_id IS NOT NULL OR (registration_upload AND reference_count = 0))
    );
  END IF;
END $$;
