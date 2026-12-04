-- #627-S1·S2. 사진 필수 등록 릴리스에서 적용한다. 무사진 행이 남으면 PostgreSQL이 변경을 거부한다.
ALTER TABLE pets ALTER COLUMN profile_photo_asset_id SET NOT NULL;
