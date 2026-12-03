package com.pawmento.question.adapter.out.persistence;

import com.pawmento.question.application.port.out.QuestionPurgePort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

// 하드 삭제(#155-R6, #511)가 지울 답변을 찾고, 가족 없는 반려동물의 질문 배정·진행을 지운다
@Component
class QuestionPurgePersistenceAdapter implements QuestionPurgePort {
  @PersistenceContext private EntityManager em;

  @Override
  public List<Long> answersWrittenBy(Long memberId) {
    return em.createQuery(
            "select a.id from QuestionAnswerJpaEntity a where a.authorMemberId = :memberId order by a.id",
            Long.class)
        .setParameter("memberId", memberId)
        .getResultList();
  }

  @Override
  public List<Long> answersOfPet(Long petId) {
    return em.createQuery(
            "select a.id from QuestionAnswerJpaEntity a where a.petId = :petId order by a.id", Long.class)
        .setParameter("petId", petId)
        .getResultList();
  }

  // 엔티티로 읽지 않고 필요한 값만 for update로 잠가 읽는다. 다른 요청이 지우는 중이면 기다린 뒤 비어 있다 (#542 리뷰)
  @Override
  public Optional<Target> lockForPurge(Long answerId) {
    List<?> rows =
        em.createNativeQuery(
                "select id, pet_id, author_member_id from question_answer where id = ?1 for update")
            .setParameter(1, answerId)
            .getResultList();
    if (rows.isEmpty()) return Optional.empty();
    Object[] row = (Object[]) rows.getFirst();
    return Optional.of(
        new Target(
            ((Number) row[0]).longValue(),
            ((Number) row[1]).longValue(),
            ((Number) row[2]).longValue()));
  }

  @Override
  public void deleteAnswer(Long answerId) {
    em.createNativeQuery("delete from question_answer where id = ?1")
        .setParameter(1, answerId)
        .executeUpdate();
  }

  // 진행 위치가 지금 배정을 가리키므로(fk_question_progress_current) 진행 → 배정 순서로 지운다.
  // 답변 삭제가 쌓아 둔 변경을 먼저 DB에 보내야 배정을 지울 때 답변 참조가 남지 않는다
  @Override
  public void deletePetQuestions(Long petId) {
    em.flush();
    em.createNativeQuery("delete from question_progress where pet_id = ?1")
        .setParameter(1, petId)
        .executeUpdate();
    em.createNativeQuery("delete from question_prompt where pet_id = ?1")
        .setParameter(1, petId)
        .executeUpdate();
  }

}
