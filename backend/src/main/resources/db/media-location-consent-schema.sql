DO $$
BEGIN
  LOCK TABLE media_assets IN SHARE ROW EXCLUSIVE MODE;
  ALTER TABLE media_assets
    ADD COLUMN IF NOT EXISTS location_consent_granted boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS location_consent_policy_version varchar(100),
    ADD COLUMN IF NOT EXISTS location_consent_granted_at timestamp(6) with time zone,
    ADD COLUMN IF NOT EXISTS location_consent_revoked_at timestamp(6) with time zone,
    ADD COLUMN IF NOT EXISTS location_consent_revision bigint NOT NULL DEFAULT 0;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_media_assets_location_consent' AND conrelid = 'media_assets'::regclass) THEN
    ALTER TABLE media_assets ADD CONSTRAINT ck_media_assets_location_consent CHECK (
      (location_consent_revision = 0 AND NOT location_consent_granted
        AND location_consent_policy_version IS NULL AND location_consent_granted_at IS NULL
        AND location_consent_revoked_at IS NULL)
      OR
      (location_consent_revision > 0 AND purpose = 'DIARY_ATTACHMENT' AND media_type = 'IMAGE'
        AND location_consent_policy_version IS NOT NULL
        AND length(trim(location_consent_policy_version)) > 0
        AND location_consent_granted_at IS NOT NULL
        AND location_consent_granted_at >= created_at AND location_consent_granted_at <= updated_at
        AND ((location_consent_granted AND location_consent_revoked_at IS NULL)
          OR (NOT location_consent_granted AND location_consent_revoked_at IS NOT NULL
            AND location_consent_revoked_at >= location_consent_granted_at
            AND location_consent_revoked_at <= updated_at)))
    );
  END IF;
END $$;
