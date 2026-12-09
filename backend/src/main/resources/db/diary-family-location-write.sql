-- 회원 테이블이 준비된 앱 초기화에서 위치 저장 확인값과 근거를 만든다.
CREATE TABLE IF NOT EXISTS diary_location_write_proofs (
  author_id BIGINT NOT NULL REFERENCES member(id) ON DELETE CASCADE,
  pet_id BIGINT NOT NULL REFERENCES pets(id) ON DELETE CASCADE,
  token UUID NOT NULL,
  consent_version INTEGER NOT NULL,
  consent_revision BIGINT NOT NULL,
  expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
  PRIMARY KEY (author_id, pet_id)
);

CREATE TABLE IF NOT EXISTS diary_location_write_evidence (
  diary_id BIGINT PRIMARY KEY REFERENCES diary_entries(id) ON DELETE CASCADE,
  consent_version INTEGER NOT NULL,
  consent_revision BIGINT NOT NULL,
  saved_at TIMESTAMP WITH TIME ZONE NOT NULL
);
