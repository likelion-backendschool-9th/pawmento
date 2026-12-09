package com.pawmento.diary.adapter.out.persistence;

import com.pawmento.diary.application.port.out.DiaryLocationWriteProofPort;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DiaryLocationWriteProofPersistence implements DiaryLocationWriteProofPort {
  private final JdbcTemplate jdbc;

  @Override
  public UUID issue(Long memberId, Long petId, int version, long revision, UUID token, Instant now,
      Instant expiresAt) {
    // 같은 회원·아이·동의의 유효한 확인값은 여러 탭에서 함께 쓸 수 있다.
    return jdbc.queryForObject("""
        insert into diary_location_write_proofs
            (author_id, pet_id, token, consent_version, consent_revision, expires_at)
        values (?, ?, ?, ?, ?, ?)
        on conflict (author_id, pet_id) do update set
            token = case when diary_location_write_proofs.consent_version = excluded.consent_version
                          and diary_location_write_proofs.consent_revision = excluded.consent_revision
                          and diary_location_write_proofs.expires_at > ?
                     then diary_location_write_proofs.token else excluded.token end,
            consent_version = excluded.consent_version,
            consent_revision = excluded.consent_revision,
            expires_at = case when diary_location_write_proofs.consent_version = excluded.consent_version
                               and diary_location_write_proofs.consent_revision = excluded.consent_revision
                               and diary_location_write_proofs.expires_at > ?
                              then diary_location_write_proofs.expires_at
                              else excluded.expires_at end
        returning token
        """, UUID.class, memberId, petId, token, version, revision, Timestamp.from(expiresAt),
        Timestamp.from(now), Timestamp.from(now));
  }

  @Override
  public boolean valid(Long memberId, Long petId, int version, long revision, UUID token, Instant now) {
    return Boolean.TRUE.equals(jdbc.queryForObject("""
        select exists (
          select 1 from diary_location_write_proofs
          where author_id=? and pet_id=? and consent_version=? and consent_revision=?
            and token=? and expires_at>?)
        """, Boolean.class, memberId, petId, version, revision, token, Timestamp.from(now)));
  }

  @Override
  public void record(Long diaryId, int version, long revision, Instant savedAt) {
    jdbc.update("""
        insert into diary_location_write_evidence (diary_id, consent_version, consent_revision, saved_at)
        values (?, ?, ?, ?)
        on conflict (diary_id) do update set consent_version=excluded.consent_version,
          consent_revision=excluded.consent_revision, saved_at=excluded.saved_at
        """, diaryId, version, revision, Timestamp.from(savedAt));
  }

  @Override
  public void clear(Long diaryId) {
    jdbc.update("delete from diary_location_write_evidence where diary_id=?", diaryId);
  }
}
