-- 회원 기간 정지 (#1017). 하나의 DO 문을 트랜잭션으로 실행하고 여러 번 실행해도 결과가 같다 (location-usage-schema.sql과 같은 방식)
DO $$
BEGIN
  LOCK TABLE member_suspension IN SHARE ROW EXCLUSIVE MODE;
  -- 지금 정지 확인과 이력(#1017-R4)은 회원별 id 내림차순으로 읽는다
  CREATE INDEX IF NOT EXISTS ix_member_suspension_member_id ON member_suspension(member_id, id DESC);
  -- 해제 시각·관리자·사유는 함께 비거나 함께 있다 (#1017-R2)
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_member_suspension_lifted'
      AND conrelid = 'member_suspension'::regclass) THEN
    ALTER TABLE member_suspension ADD CONSTRAINT ck_member_suspension_lifted CHECK (
      (lifted_at IS NULL AND lifted_by IS NULL AND lift_reason IS NULL)
      OR (lifted_at IS NOT NULL AND lifted_by IS NOT NULL AND lift_reason IS NOT NULL));
  END IF;
END $$;
