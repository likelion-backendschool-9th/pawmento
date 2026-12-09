package com.pawmento.diary.adapter.out.persistence;

import com.pawmento.diary.application.port.out.SaveDiaryLocationSharePreviewPort;
import com.pawmento.diary.application.port.out.ConsumeDiaryLocationSharePreviewPort;
import com.pawmento.diary.application.port.out.ReplaceDiaryLocationSharesPort;
import com.pawmento.diary.application.port.out.LoadDiaryLocationSharesPort;
import com.pawmento.diary.application.port.out.LoadDiaryFamilyLocationReadPolicyPort;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DiaryLocationSharePersistence implements
    SaveDiaryLocationSharePreviewPort, ConsumeDiaryLocationSharePreviewPort,
    ReplaceDiaryLocationSharesPort, LoadDiaryLocationSharesPort {
  private final JdbcTemplate jdbc;
  private final NamedParameterJdbcTemplate named;
  private final LoadDiaryFamilyLocationReadPolicyPort readPolicy;

  @Override
  public void issue(Long memberId, Long petId, UUID token, String roster, String version,
      Instant expiresAt) {
    jdbc.update("""
        insert into diary_location_share_previews
          (author_id,pet_id,token,roster,notice_version,expires_at) values (?,?,?,?,?,?)
        on conflict (author_id,pet_id) do update set token=excluded.token,roster=excluded.roster,
          notice_version=excluded.notice_version,expires_at=excluded.expires_at
        """, memberId, petId, token, roster, version, Timestamp.from(expiresAt));
  }

  @Override
  public boolean consume(Long memberId, Long petId, UUID token, String roster, String version,
      Instant now) {
    return jdbc.update("""
        delete from diary_location_share_previews
        where author_id=? and pet_id=? and token=? and roster=? and notice_version=? and expires_at>?
        """, memberId, petId, token, roster, version, Timestamp.from(now)) == 1;
  }

  @Override
  public void replace(Long diaryId, List<Long> recipients, String version, Instant now) {
    jdbc.update("delete from diary_location_shares where diary_id=?", diaryId);
    for (Long recipient : recipients)
      jdbc.update("""
          insert into diary_location_shares (diary_id,recipient_id,notice_version,consented_at)
          values (?,?,?,?)
          """, diaryId, recipient, version, Timestamp.from(now));
  }

  @Override
  public Set<Long> sharedDiaryIds(Long memberId, Long petId, List<Long> diaryIds) {
    var policy = readPolicy.load();
    if (policy.accountBased()) {
      var params = new MapSqlParameterSource()
          .addValue("petId", petId)
          .addValue("diaryIds", diaryIds)
          .addValue("consentVersion", policy.consentVersion())
          .addValue("historySince", Objects.toString(policy.verifiedHistorySince(), null));
      return Set.copyOf(named.queryForList("""
          select d.id from diary_entries d
          where d.pet_id=:petId and d.id in (:diaryIds)
            and diary_location_account_readable(d.id, :consentVersion, cast(:historySince as timestamptz))
          """, params, Long.class));
    }
    return Set.copyOf(named.queryForList("""
        select s.diary_id from diary_location_shares s join diary_entries d on d.id=s.diary_id
        where s.recipient_id=:memberId and d.pet_id=:petId and s.diary_id in (:diaryIds)
        """, Map.of("memberId", memberId, "petId", petId, "diaryIds", diaryIds), Long.class));
  }
}
