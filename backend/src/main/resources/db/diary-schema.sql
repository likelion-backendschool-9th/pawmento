-- 하나의 DO 문을 트랜잭션으로 실행한다. 동시 초기화도 테이블 잠금으로 직렬화한다.
DO $$
BEGIN
  LOCK TABLE diary_entries IN SHARE ROW EXCLUSIVE MODE;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'fk_diary_entries_pet' AND conrelid = 'diary_entries'::regclass) THEN
    ALTER TABLE diary_entries ADD CONSTRAINT fk_diary_entries_pet
      FOREIGN KEY (pet_id) REFERENCES pets(id) ON DELETE RESTRICT NOT DEFERRABLE;
  END IF;
  -- 연결 종료로 해제되지 않는 외부 전송 예약. 실행 종료를 확인하기 전에는 자동 만료하지 않는다.
  CREATE TABLE IF NOT EXISTS diary_location_disclosure_gate (
    pet_id BIGINT PRIMARY KEY,
    token UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
  );
  CREATE TABLE IF NOT EXISTS diary_location_share_previews (
    author_id BIGINT NOT NULL,
    pet_id BIGINT NOT NULL REFERENCES pets(id) ON DELETE CASCADE,
    token UUID NOT NULL,
    roster TEXT NOT NULL,
    notice_version VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (author_id, pet_id)
  );
  CREATE TABLE IF NOT EXISTS diary_location_shares (
    diary_id BIGINT NOT NULL REFERENCES diary_entries(id) ON DELETE CASCADE,
    recipient_id BIGINT NOT NULL,
    notice_version VARCHAR(64) NOT NULL,
    consented_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (diary_id, recipient_id)
  );
  -- 추억 지도는 이 뷰의 수신자 조건을 적용한 뒤 핀 조회 한도를 건다.
  CREATE OR REPLACE VIEW diary_location_share_read_access AS
    SELECT diary_id, recipient_id FROM diary_location_shares;
  -- 기존 행은 미이관(NULL)으로 남겨 NONE으로 기존 지도 값을 덮어쓰지 않는다.
  ALTER TABLE diary_entries ADD COLUMN IF NOT EXISTS location_mode VARCHAR(16);
  ALTER TABLE diary_entries ADD COLUMN IF NOT EXISTS location_latitude DOUBLE PRECISION;
  ALTER TABLE diary_entries ADD COLUMN IF NOT EXISTS location_longitude DOUBLE PRECISION;
  ALTER TABLE diary_entries ADD COLUMN IF NOT EXISTS location_place_name VARCHAR(255);
  ALTER TABLE diary_entries ADD COLUMN IF NOT EXISTS location_source_asset_id BIGINT;
  ALTER TABLE diary_entries ADD COLUMN IF NOT EXISTS location_consent_revision BIGINT;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint c JOIN pg_description d ON d.objoid=c.oid AND d.classoid='pg_constraint'::regclass
      WHERE d.description='diary-location-auto-v1' AND c.conname='ck_diary_entries_location_intent' AND c.conrelid='diary_entries'::regclass) THEN
    ALTER TABLE diary_entries DROP CONSTRAINT IF EXISTS diary_entries_location_mode_check;
    ALTER TABLE diary_entries DROP CONSTRAINT IF EXISTS ck_diary_entries_location_intent;
    ALTER TABLE diary_entries ADD CONSTRAINT ck_diary_entries_location_intent CHECK ((
      (location_mode IS NULL AND location_latitude IS NULL AND location_longitude IS NULL AND location_place_name IS NULL)
      OR (location_mode IS NOT NULL AND location_mode='NONE' AND location_latitude IS NULL AND location_longitude IS NULL AND location_place_name IS NULL)
      OR (location_mode IS NOT NULL AND location_mode='AUTO' AND (
          (location_latitude IS NULL AND location_longitude IS NULL AND location_place_name IS NULL
              AND location_source_asset_id IS NULL AND location_consent_revision IS NULL)
          OR (location_latitude IS NOT NULL AND location_longitude IS NOT NULL
              AND location_latitude BETWEEN -90 AND 90 AND location_longitude BETWEEN -180 AND 180
              AND location_source_asset_id IS NOT NULL AND location_source_asset_id>0
              AND location_consent_revision IS NOT NULL AND location_consent_revision>0)))
      OR (location_mode IS NOT NULL AND location_mode='MANUAL' AND location_latitude IS NOT NULL AND location_longitude IS NOT NULL
          AND location_latitude BETWEEN -90 AND 90 AND location_longitude BETWEEN -180 AND 180)
    ) AND (location_mode IS NOT DISTINCT FROM 'AUTO' OR (location_source_asset_id IS NULL AND location_consent_revision IS NULL)));
    COMMENT ON CONSTRAINT ck_diary_entries_location_intent ON diary_entries IS 'diary-location-auto-v1';
  END IF;
  CREATE INDEX IF NOT EXISTS ix_diary_entries_pet_date_id
    ON diary_entries(pet_id, recorded_date DESC, id DESC);
  -- 관리자 첫 기록 집계: 저장 시각 구간의 작성자와 작성자별 최초 저장 시각 (#802)
  CREATE INDEX IF NOT EXISTS ix_diary_entries_created_at_author ON diary_entries(created_at, created_by);
  CREATE INDEX IF NOT EXISTS ix_diary_entries_author_created_at ON diary_entries(created_by, created_at);
  -- 복합 인덱스의 첫 컬럼으로 FK 검사와 petId 존재 조회도 처리한다.
  DROP INDEX IF EXISTS ix_diary_entries_pet_id;
  CREATE TABLE IF NOT EXISTS diary_attachments (
    diary_id BIGINT NOT NULL REFERENCES diary_entries(id) ON DELETE CASCADE,
    asset_id BIGINT NOT NULL REFERENCES media_assets(id) ON DELETE RESTRICT,
    sort_order INTEGER NOT NULL CHECK(sort_order>=0),
    PRIMARY KEY(diary_id,asset_id),
    UNIQUE(diary_id,sort_order)
  );
  -- JPA also maps this table; CREATE TABLE IF NOT EXISTS alone does not add constraints after Hibernate creates it.
  -- Renaming record_id does not rename its constraints. Match the definition, not its name.
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid='diary_attachments'::regclass AND contype='f'
      AND confrelid='diary_entries'::regclass AND confdeltype='c'
      AND conkey=ARRAY[(SELECT attnum FROM pg_attribute WHERE attrelid='diary_attachments'::regclass AND attname='diary_id')]::smallint[]
      AND confkey=ARRAY[(SELECT attnum FROM pg_attribute WHERE attrelid='diary_entries'::regclass AND attname='id')]::smallint[]
  ) THEN
    ALTER TABLE diary_attachments ADD CONSTRAINT diary_attachments_diary_id_fkey FOREIGN KEY (diary_id) REFERENCES diary_entries(id) ON DELETE CASCADE;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='diary_attachments'::regclass AND conname='diary_attachments_asset_id_fkey') THEN
    ALTER TABLE diary_attachments ADD CONSTRAINT diary_attachments_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES media_assets(id) ON DELETE RESTRICT;
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid='diary_attachments'::regclass AND contype='u' AND cardinality(conkey)=2
      AND conkey @> ARRAY[
        (SELECT attnum FROM pg_attribute WHERE attrelid='diary_attachments'::regclass AND attname='diary_id'),
        (SELECT attnum FROM pg_attribute WHERE attrelid='diary_attachments'::regclass AND attname='sort_order')
      ]::smallint[]
  ) THEN
    ALTER TABLE diary_attachments ADD CONSTRAINT diary_attachments_diary_id_sort_order_key UNIQUE (diary_id,sort_order);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='diary_attachments'::regclass AND conname='diary_attachments_sort_order_check') THEN
    ALTER TABLE diary_attachments ADD CONSTRAINT diary_attachments_sort_order_check CHECK (sort_order>=0);
  END IF;
  CREATE INDEX IF NOT EXISTS ix_diary_attachments_asset ON diary_attachments(asset_id);
END $$;

-- 일기와 기억 지도에서 원본 위치와 핀이 일치하는 기록에 같은 계정 제공 판정을 적용한다.
CREATE OR REPLACE FUNCTION diary_location_account_readable(
    target_diary_id BIGINT, consent_version INTEGER, history_since TIMESTAMP WITH TIME ZONE)
RETURNS BOOLEAN
LANGUAGE SQL STABLE AS $$
  SELECT EXISTS (
    SELECT 1
    FROM diary_entries d
    JOIN diary_location l ON l.diary_id = d.id AND l.pet_id = d.pet_id AND l.created_by = d.created_by
    JOIN member author ON author.id = d.created_by
    WHERE d.id = target_diary_id
      AND author.status = 'ACTIVE' AND consent_version > 0
      AND author.location_consent_version = consent_version AND author.location_consent_revision > 0
      AND d.version = l.source_revision
      AND d.location_latitude = l.latitude AND d.location_longitude = l.longitude
      AND d.location_place_name IS NOT DISTINCT FROM l.place_name
      AND NOT EXISTS (
        SELECT 1 FROM location_revocation r WHERE r.member_id = author.id
          AND (r.status = 'PROCESSING' OR l.created_at <= r.created_at
            OR (d.location_mode = 'MANUAL' AND d.created_at <= r.created_at)
            OR (d.location_mode = 'AUTO' AND d.location_consent_revision <= r.expected_revision))
      )
      AND (
        (d.location_mode = 'MANUAL' AND l.source = 'MANUAL' AND l.source_asset_id IS NULL)
        OR (d.location_mode = 'AUTO' AND l.source = 'PHOTO_EXIF'
            AND d.location_source_asset_id = l.source_asset_id
            AND d.location_consent_revision <= author.location_consent_revision)
      )
      -- 핀 복구 시각만으로 이전 위치가 새로 저장됐다고 볼 수 없다. MANUAL에는 별도 위치 세대가 없다.
      AND (
        (author.last_location_revoked_at IS NULL AND author.last_location_revoked_revision IS NULL
          AND d.created_at >= history_since AND l.created_at >= history_since)
        OR (author.last_location_revoked_at IS NOT NULL AND author.last_location_revoked_revision IS NOT NULL
          AND author.last_location_revoked_revision < author.location_consent_revision
          AND l.created_at > author.last_location_revoked_at
          AND ((d.location_mode = 'MANUAL' AND d.created_at > author.last_location_revoked_at)
            OR (d.location_mode = 'AUTO' AND d.location_consent_revision > author.last_location_revoked_revision)))
      )
  );
$$;
