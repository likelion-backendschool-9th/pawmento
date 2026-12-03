-- 하나의 DO 문을 트랜잭션으로 실행한다. 동시 초기화도 테이블 잠금으로 직렬화한다.
DO $$
BEGIN
  LOCK TABLE postcards IN SHARE ROW EXCLUSIVE MODE;
  -- 이미 제거된 DB에서는 ALTER TABLE의 배타 잠금을 피한다.
  IF EXISTS (SELECT 1 FROM pg_attribute
      WHERE attrelid = 'postcards'::regclass
        AND attname = 'source_pet_breed' AND NOT attisdropped) THEN
    ALTER TABLE postcards DROP COLUMN IF EXISTS source_pet_breed;
  END IF;
  -- 질문 답변 원본을 허용하는 제약으로 한 번만 바꾼다 (#125-S5).
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_postcards_source_kind_v2' AND conrelid = 'postcards'::regclass) THEN
    ALTER TABLE postcards DROP CONSTRAINT IF EXISTS postcards_source_kind_check;
    ALTER TABLE postcards ADD CONSTRAINT ck_postcards_source_kind_v2
      CHECK (source_kind IN ('DIARY', 'QUESTION_ANSWER'));
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'fk_postcard_pet' AND conrelid = 'postcards'::regclass) THEN
    ALTER TABLE postcards ADD CONSTRAINT fk_postcard_pet
      FOREIGN KEY (pet_id) REFERENCES pets(id) ON DELETE RESTRICT NOT DEFERRABLE;
  END IF;
  CREATE INDEX IF NOT EXISTS ix_postcards_pet_id ON postcards(pet_id, id DESC);
  CREATE INDEX IF NOT EXISTS ix_postcards_processing
    ON postcards(id) WHERE status = 'PROCESSING';
END $$;

-- 하루 횟수. 엽서 행과 따로 세어 엽서를 지워도 줄지 않는다.
CREATE TABLE IF NOT EXISTS postcard_daily_total (
  usage_date DATE PRIMARY KEY,
  count INTEGER NOT NULL CHECK (count >= 0)
);
CREATE TABLE IF NOT EXISTS postcard_daily_usage (
  usage_date DATE NOT NULL,
  member_id BIGINT NOT NULL,
  count INTEGER NOT NULL CHECK (count >= 0),
  PRIMARY KEY (usage_date, member_id)
);
