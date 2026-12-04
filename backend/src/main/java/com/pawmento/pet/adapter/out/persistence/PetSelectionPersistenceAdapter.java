package com.pawmento.pet.adapter.out.persistence;

import com.pawmento.pet.application.port.out.PetSelectionPort;
import com.pawmento.pet.application.exception.PetSelectionConflictException;
import com.pawmento.pet.domain.PetSelection;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PetSelectionPersistenceAdapter implements PetSelectionPort {
  private final EntityManager em;

  @Override
  public PetSelection find(Long memberId) {
    var entity = em.find(PetSelectionJpaEntity.class, memberId);
    return entity == null ? PetSelection.empty() : entity.toDomain();
  }

  @Override
  public PetSelection lock(Long memberId) {
    // 아직 행이 없는 첫 선택도 회원별로 직렬화한다. 기존 행/다른 반려동물 선택에도 같은 잠금을 쓴다.
    em.createNativeQuery("select 1 from (select pg_advisory_xact_lock(hashtextextended("
        + "'pet-selection:' || cast(:memberId as text), 0))) as locked", Integer.class)
        .setParameter("memberId", memberId).getSingleResult();
    var entity = em.find(PetSelectionJpaEntity.class, memberId);
    if (entity == null) return PetSelection.empty();
    // pet 삭제의 선택 정리와도 같은 행 잠금 경계를 유지한다.
    em.refresh(entity, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
    return entity.toDomain();
  }

  private void requireVersion(PetSelection selection, long expected) {
    if (!selection.hasVersion(expected)) throw new PetSelectionConflictException();
  }

  @Override
  public PetSelection save(Long memberId, Long petId, long expectedVersion) {
    var entity = em.find(PetSelectionJpaEntity.class, memberId);
    if (entity == null) {
      requireVersion(PetSelection.empty(), expectedVersion);
      entity = PetSelectionJpaEntity.empty(memberId);
      em.persist(entity); em.flush();
    }
    requireVersion(entity.toDomain(), expectedVersion);
    // 초기 빈 버전 0 → 첫 선택 1. 초기 GET의 0으로 첫 선택을 다시 덮지 못한다.
    entity.select(petId); em.flush();
    return entity.toDomain();
  }
}
