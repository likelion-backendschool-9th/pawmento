DO $$
BEGIN
  PERFORM pg_advisory_xact_lock(hashtextextended(
    'media-location-candidate-schema:' || ('media_asset_location'::regclass::oid)::text, 0));
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
    WHERE conname = 'fk_media_asset_location_asset' AND conrelid = 'media_asset_location'::regclass) THEN
    ALTER TABLE media_asset_location ADD CONSTRAINT fk_media_asset_location_asset
      FOREIGN KEY (asset_id) REFERENCES media_assets(id) ON DELETE CASCADE;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
    WHERE conname = 'ck_media_asset_location_value' AND conrelid = 'media_asset_location'::regclass) THEN
    ALTER TABLE media_asset_location ADD CONSTRAINT ck_media_asset_location_value CHECK (
      source = 'EXIF' AND consent_revision > 0
      AND latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180
    );
  END IF;
END $$;
