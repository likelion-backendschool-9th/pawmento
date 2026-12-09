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
    LEFT JOIN diary_location_write_evidence e ON e.diary_id = d.id
    WHERE d.id = target_diary_id
      AND author.status = 'ACTIVE' AND $2 > 0
      AND author.location_consent_version = $2 AND author.location_consent_revision > 0
      AND d.version = l.source_revision
      AND d.location_latitude = l.latitude AND d.location_longitude = l.longitude
      AND d.location_place_name IS NOT DISTINCT FROM l.place_name
      AND NOT EXISTS (
        SELECT 1 FROM location_revocation r WHERE r.member_id = author.id
          AND (r.status = 'PROCESSING'
            OR (e.diary_id IS NOT NULL AND (e.saved_at <= r.created_at OR e.consent_revision <= r.expected_revision))
            OR (e.diary_id IS NULL AND (l.created_at <= r.created_at
              OR (d.location_mode = 'MANUAL' AND d.created_at <= r.created_at)
              OR (d.location_mode = 'AUTO' AND d.location_consent_revision <= r.expected_revision))))
      )
      AND (
        (d.location_mode = 'MANUAL' AND l.source = 'MANUAL' AND l.source_asset_id IS NULL)
        OR (d.location_mode = 'AUTO' AND l.source = 'PHOTO_EXIF'
            AND d.location_source_asset_id = l.source_asset_id
            AND (e.diary_id IS NOT NULL OR d.location_consent_revision <= author.location_consent_revision))
      )
      AND (
        (e.diary_id IS NOT NULL AND e.consent_version = $2
          AND e.consent_revision <= author.location_consent_revision
          AND (
            (author.last_location_revoked_at IS NULL AND author.last_location_revoked_revision IS NULL)
            OR (e.saved_at > author.last_location_revoked_at
              AND e.consent_revision > author.last_location_revoked_revision)))
        -- 확인값이 없던 기록은 검증된 과거 이력과 기존 철회 조건을 적용한다.
        OR (e.diary_id IS NULL AND (
          (author.last_location_revoked_at IS NULL AND author.last_location_revoked_revision IS NULL
            AND d.created_at >= history_since AND l.created_at >= history_since)
          OR (author.last_location_revoked_at IS NOT NULL AND author.last_location_revoked_revision IS NOT NULL
            AND author.last_location_revoked_revision < author.location_consent_revision
            AND l.created_at > author.last_location_revoked_at
            AND ((d.location_mode = 'MANUAL' AND d.created_at > author.last_location_revoked_at)
              OR (d.location_mode = 'AUTO' AND d.location_consent_revision > author.last_location_revoked_revision)))))
      )
  );
$$;
