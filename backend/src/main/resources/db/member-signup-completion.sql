-- 가입 완료 집계(#815, #751-R1). 이 열이 생기기 전 회원(UNKNOWN) 중 판별할 수 있는 회원만 채운다.
-- 하나의 DO 문을 트랜잭션으로 실행하고 여러 번 실행해도 결과가 같다 (location-usage-schema.sql과 같은 방식)
DO $$
BEGIN
  LOCK TABLE member IN SHARE ROW EXCLUSIVE MODE;
  -- 동의와 함께 가입한 이메일 회원: 회원 행과 동의 이력이 같은 시각으로 저장됐다
  UPDATE member m
     SET signup_completion = 'COMPLETED', signup_completed_at = m.created_at
   WHERE m.signup_completion = 'UNKNOWN'
     AND EXISTS (SELECT 1 FROM member_consent c WHERE c.member_id = m.id AND c.agreed_at = m.created_at);
  -- 막기가 켜진 뒤 소셜로 가입해 아직 동의를 기다리는 회원: 첫 필수 동의 때 완료로 바뀐다
  UPDATE member
     SET signup_completion = 'PENDING'
   WHERE signup_completion = 'UNKNOWN' AND consent_version = 0;
  -- 관리자 집계는 완료 시각 범위로 찾는다
  CREATE INDEX IF NOT EXISTS idx_member_signup_completed_at
    ON member(signup_completed_at) WHERE signup_completion = 'COMPLETED';
END $$;
