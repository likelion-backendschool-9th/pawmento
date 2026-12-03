package com.pawmento.question.application.port.out;

import java.util.List;

// 하드 삭제가 지울 답변을 찾고, 가족 없는 반려동물의 질문 배정·진행을 지운다 (#155-R6)
public interface QuestionPurgePort {
  // 답변을 잠글 때 반려동물 id가 함께 필요하다(QuestionAnswerStorePort.lock)
  record AnswerKey(Long petId, Long answerId) {}

  // 잠금 순서가 매번 같도록 답변 id 오름차순이다
  List<AnswerKey> answersWrittenBy(Long memberId);

  List<AnswerKey> answersOfPet(Long petId);

  // 답변을 모두 지운 뒤 부른다. 진행 위치가 지금 배정을 가리키므로 진행 → 배정 순서로 지운다
  void deletePetQuestions(Long petId);
}
