package com.pawmento.postcard.adapter.out.persistence;

import com.pawmento.postcard.application.port.out.PurgePostcardsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// 하드 삭제(#155-R6)용으로 엽서 행과 회원의 하루 사용량을 쿼리로 지운다. 엔티티로 읽지 않는다
@Component
@RequiredArgsConstructor
class PostcardPurgePersistenceAdapter implements PurgePostcardsPort {
  private final JdbcTemplate jdbc;

  @Override
  public void deleteOwnedBy(Long memberId) {
    jdbc.update("DELETE FROM postcards WHERE owner_member_id = ?", memberId);
  }

  // 회원당 하루 횟수만 지운다. 전체 하루 횟수(postcard_daily_total)는 남긴다 (Q10)
  @Override
  public void deleteUsageOf(Long memberId) {
    jdbc.update("DELETE FROM postcard_daily_usage WHERE member_id = ?", memberId);
  }

  @Override
  public void deleteOfPet(Long petId) {
    jdbc.update("DELETE FROM postcards WHERE pet_id = ?", petId);
  }
}
