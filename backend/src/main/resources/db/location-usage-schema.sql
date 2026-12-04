-- 하나의 DO 문을 트랜잭션으로 실행한다. 동시 초기화도 테이블 잠금으로 직렬화한다 (report-schema.sql과 같음)
DO $$
BEGIN
  LOCK TABLE location_usage_records IN SHARE ROW EXCLUSIVE MODE;
  -- 가족 표시는 같은 날·같은 주인·같은 가족·같은 취득경로마다 한 줄이다 (#510 Q2)
  CREATE UNIQUE INDEX IF NOT EXISTS ux_location_usage_family_daily
    ON location_usage_records(member_id, recipient_member_id, source, used_on) WHERE purpose = 'FAMILY_VIEW';
  -- 열람(문의)과 철회·하드 삭제 때 회원별로 찾는다
  CREATE INDEX IF NOT EXISTS ix_location_usage_member ON location_usage_records(member_id);
  CREATE INDEX IF NOT EXISTS ix_location_usage_recipient ON location_usage_records(recipient_member_id)
    WHERE recipient_member_id IS NOT NULL;
  -- 6개월 정리
  CREATE INDEX IF NOT EXISTS ix_location_usage_used_at ON location_usage_records(used_at);
END $$;
