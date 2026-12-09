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
