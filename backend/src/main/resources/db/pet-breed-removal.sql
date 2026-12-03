-- 이미 제거된 DB에서는 ALTER TABLE의 배타 잠금을 피한다.
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_attribute
      WHERE attrelid = 'pets'::regclass AND attname = 'breed' AND NOT attisdropped) THEN
    ALTER TABLE pets DROP COLUMN IF EXISTS breed;
  END IF;
END $$;
