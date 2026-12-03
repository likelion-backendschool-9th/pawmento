package com.pawmento.question.adapter.out.persistence;

import com.pawmento.question.application.port.out.QuestionPurgePort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import org.springframework.stereotype.Component;

// 하드 삭제(#155-R6, #511)가 지울 답변을 찾고, 가족 없는 반려동물의 질문 배정·진행을 지운다
@Component
class QuestionPurgePersistenceAdapter implements QuestionPurgePort {
  @PersistenceContext private EntityManager em;

  @Override
  public List<AnswerKey> answersWrittenBy(Long memberId) {
    return keys(
        em.createQuery(
                "select a.petId, a.id from QuestionAnswerJpaEntity a"
                    + " where a.authorMemberId = :memberId order by a.id",
                Object[].class)
            .setParameter("memberId", memberId)
            .getResultList());
  }

  @Override
  public List<AnswerKey> answersOfPet(Long petId) {
    return keys(
        em.createQuery(
                "select a.petId, a.id from QuestionAnswerJpaEntity a"
                    + " where a.petId = :petId order by a.id",
                Object[].class)
            .setParameter("petId", petId)
            .getResultList());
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

  private static List<AnswerKey> keys(List<Object[]> rows) {
    return rows.stream().map(row -> new AnswerKey((Long) row[0], (Long) row[1])).toList();
  }
}
