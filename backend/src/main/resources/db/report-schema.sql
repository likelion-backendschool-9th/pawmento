-- 하나의 DO 문을 트랜잭션으로 실행한다. 동시 초기화도 테이블 잠금으로 직렬화한다.
-- 대상(target_type, target_id)과 회원은 FK로 묶지 않는다. 대상 존재는 접수할 때 대상 도메인이 확인한다
DO $$
BEGIN
  LOCK TABLE reports IN SHARE ROW EXCLUSIVE MODE;
  -- 같은 회원의 같은 대상 처리 대기 신고는 하나다. 이름은 ReportJpaEntity.PENDING_UNIQUE_INDEX와 같다
  CREATE UNIQUE INDEX IF NOT EXISTS ux_reports_pending
    ON reports(target_type, target_id, reporter_id) WHERE status = 'PENDING';
  -- 운영 목록: 상태별 id 내림차순 커서
  CREATE INDEX IF NOT EXISTS ix_reports_status_id ON reports(status, id DESC);
  -- 재신고 판정: 같은 회원의 같은 대상 신고 중 가장 최근 것
  CREATE INDEX IF NOT EXISTS ix_reports_target_reporter ON reports(target_type, target_id, reporter_id, id DESC);
  -- 관리자 회원 관련 신고(#748-R2): 신고자와 대상 작성자 기준 id 내림차순. 두 인덱스를 BitmapOr로 합쳐 읽는다
  CREATE INDEX IF NOT EXISTS ix_reports_reporter_id ON reports(reporter_id, id DESC);
  CREATE INDEX IF NOT EXISTS ix_reports_target_author_id ON reports(target_author_id, id DESC);
  -- 기각 뒤 같은 버전 재신고 경합(#92-S6): 같은 회원의 같은 대상·같은 스냅샷 버전 신고는 하나다.
  -- 이름은 ReportJpaEntity.VERSION_UNIQUE_INDEX와 같다
  CREATE UNIQUE INDEX IF NOT EXISTS ux_reports_target_reporter_version
    ON reports(target_type, target_id, reporter_id, snapshot_target_version);
  -- 처리 필드(#92 처리 저장과 순서): PENDING이면 셋 다 null이고 RESOLVED·DISMISSED면 셋 다 있다.
  -- NOT VALID라 이미 있는 행은 검사하지 않고 새로 쓰거나 고치는 행만 검사한다. 기존 행 때문에 앱 시작이 막히지 않게 한다
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_reports_processed'
      AND conrelid = 'reports'::regclass) THEN
    ALTER TABLE reports ADD CONSTRAINT ck_reports_processed CHECK (
      (status <> 'PENDING' OR (processed_by IS NULL AND processed_at IS NULL AND resolution_note IS NULL))
      AND (status NOT IN ('RESOLVED', 'DISMISSED')
        OR (processed_by IS NOT NULL AND processed_at IS NOT NULL AND resolution_note IS NOT NULL))) NOT VALID;
  END IF;
END $$;
