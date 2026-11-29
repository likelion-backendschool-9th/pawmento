DO $$
BEGIN
  -- 여러 서버의 동시 이관을 직렬화하되 일반 조회의 테이블 잠금과 경합하지 않는다.
  PERFORM pg_advisory_xact_lock(hashtextextended(
    'media-location-consent-schema:' || ('media_assets'::regclass::oid)::text, 0));
  IF EXISTS (
    SELECT 1 FROM unnest(ARRAY[
      'location_consent_granted', 'location_consent_policy_version',
      'location_consent_granted_at', 'location_consent_revoked_at', 'location_consent_revision'
    ]) AS required(name)
    WHERE NOT EXISTS (SELECT 1 FROM pg_attribute
      WHERE attrelid = 'media_assets'::regclass AND attname = required.name AND NOT attisdropped)
  ) THEN
    ALTER TABLE media_assets
    ADD COLUMN IF NOT EXISTS location_consent_granted boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS location_consent_policy_version varchar(100),
    ADD COLUMN IF NOT EXISTS location_consent_granted_at timestamp(6) with time zone,
    ADD COLUMN IF NOT EXISTS location_consent_revoked_at timestamp(6) with time zone,
    ADD COLUMN IF NOT EXISTS location_consent_revision bigint NOT NULL DEFAULT 0;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_media_assets_location_consent_v2' AND conrelid = 'media_assets'::regclass) THEN
    -- 기존 trim 제약도 최초 한 번만 교체한다. 이후 기동에서는 DDL을 실행하지 않는다.
    ALTER TABLE media_assets DROP CONSTRAINT IF EXISTS ck_media_assets_location_consent;
    ALTER TABLE media_assets ADD CONSTRAINT ck_media_assets_location_consent_v2 CHECK (
      (location_consent_revision = 0 AND NOT location_consent_granted
        AND location_consent_policy_version IS NULL AND location_consent_granted_at IS NULL
        AND location_consent_revoked_at IS NULL)
      OR
      (location_consent_revision > 0 AND purpose = 'DIARY_ATTACHMENT' AND media_type = 'IMAGE'
        AND location_consent_policy_version IS NOT NULL
        -- Java 21 Character.isWhitespace / String.isBlank와 같은 문자 집합.
        -- NBSP(U+00A0/U+2007/U+202F)는 Java도 공백으로 보지 않으므로 제외한다.
        AND length(btrim(location_consent_policy_version,
          U&'\0009\000A\000B\000C\000D\001C\001D\001E\001F\0020\1680'
          || U&'\2000\2001\2002\2003\2004\2005\2006\2008\2009\200A\2028\2029\205F\3000')) > 0
        AND location_consent_granted_at IS NOT NULL
        AND location_consent_granted_at >= created_at AND location_consent_granted_at <= updated_at
        AND ((location_consent_granted AND location_consent_revoked_at IS NULL)
          OR (NOT location_consent_granted AND location_consent_revoked_at IS NOT NULL
            AND location_consent_revoked_at >= location_consent_granted_at
            AND location_consent_revoked_at <= updated_at)))
    );
  END IF;
END $$;
