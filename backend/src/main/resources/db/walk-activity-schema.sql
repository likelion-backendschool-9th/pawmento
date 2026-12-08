-- 산책 중 남기는 기록을 사진만 쓴다 (#979-R6). 하나의 DO 문을 트랜잭션으로 실행하고, 동시 초기화는 테이블 잠금으로 직렬화한다.
-- Kind에서 배변·소변을 뺐으므로 남은 행이 있으면 산책 상세를 읽을 때 오류가 난다. 같은 배포에서 지운다 (#979-S15)
DO $$
BEGIN
  LOCK TABLE walk_activities IN SHARE ROW EXCLUSIVE MODE;
  DELETE FROM walk_activities WHERE kind IN ('STOOL', 'URINE');
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
      WHERE conname = 'ck_walk_activities_kind_v2' AND conrelid = 'walk_activities'::regclass) THEN
    ALTER TABLE walk_activities DROP CONSTRAINT IF EXISTS walk_activities_kind_check;
    ALTER TABLE walk_activities ADD CONSTRAINT ck_walk_activities_kind_v2 CHECK (kind = 'PHOTO');
  END IF;
END $$;
