-- 하나의 DO 문을 트랜잭션으로 실행한다. 동시 초기화도 테이블 잠금으로 직렬화한다 (report-schema.sql과 같음)
DO $$
BEGIN
  LOCK TABLE location_usage_records IN SHARE ROW EXCLUSIVE MODE;
  -- 같은 날 같은 내용(주인·용도·취득경로·제공받는 자·받은 회원)은 한 줄이다 (#510-R1, #664 리뷰).
  -- 받은 회원이 하드 삭제돼 비워진 가족 표시 줄은 빼서 서로 다른 탈퇴 회원의 줄이 부딪히지 않게 한다
  CREATE UNIQUE INDEX IF NOT EXISTS ux_location_usage_daily
    ON location_usage_records(member_id, purpose, source, recipient, coalesce(recipient_member_id, 0), used_on)
    WHERE NOT (recipient = 'FAMILY' AND recipient_member_id IS NULL);
  -- 열람(문의)과 철회·하드 삭제 때 회원별로 찾는다
  CREATE INDEX IF NOT EXISTS ix_location_usage_member ON location_usage_records(member_id);
  CREATE INDEX IF NOT EXISTS ix_location_usage_recipient ON location_usage_records(recipient_member_id)
    WHERE recipient_member_id IS NOT NULL;
  -- 6개월 정리
  CREATE INDEX IF NOT EXISTS ix_location_usage_used_at ON location_usage_records(used_at);
END $$;
