package com.pawmento.map.adapter.out.persistence;

import com.pawmento.map.application.exception.LocationSearchBudgetUnavailableException;
import com.pawmento.map.application.port.out.DeleteMemberLocationSearchBudgetsPort;
import com.pawmento.map.domain.LocationSearchBudgetPolicy.Scope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 예약용 REQUIRES_NEW와 분리하여 회원 삭제 트랜잭션에 참여한다. */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class LocationSearchBudgetPurgeJpaAdapter implements DeleteMemberLocationSearchBudgetsPort {
  private final LocationSearchBudgetJpaRepository repository;

  @Override
  public void deleteOfMember(Long memberId) {
    MapPersistenceOperations.execute(
        () -> { repository.deleteOfMember(Scope.MEMBER, memberId); },
        LocationSearchBudgetUnavailableException::new);
  }
}
