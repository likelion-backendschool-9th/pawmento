package com.pawmento.question.application.port.out;

import java.util.List;
import java.util.Optional;

// 하드 삭제가 지울 답변을 찾아 잠그고 지운다. 가족 없는 반려동물의 질문 배정·진행도 지운다 (#155-R6)
public interface QuestionPurgePort {
  // 삭제에 필요한 값만 담는다. 도메인으로 복원하지 않아, 저장 값이 어긋난 답변도 지울 수 있다 (#542 리뷰)
  record Target(Long answerId, Long petId, Long authorMemberId) {}

  // 잠금 순서가 매번 같도록 답변 id 오름차순이다
  List<Long> answersWrittenBy(Long memberId);

  List<Long> answersOfPet(Long petId);

  // 행을 잠그고 삭제에 필요한 값만 읽는다. 기다리는 사이 지워졌으면 비어 있다
  Optional<Target> lockForPurge(Long answerId);

  // 첨부 연결을 먼저 지운 뒤 부른다
  void deleteAnswer(Long answerId);

  // 답변을 모두 지운 뒤 부른다. 진행 위치가 지금 배정을 가리키므로 진행 → 배정 순서로 지운다
  void deletePetQuestions(Long petId);
}
