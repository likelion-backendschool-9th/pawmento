package com.pawmento.question.application.port.in;

// 회원 하드 삭제(#155-R6, #511)가 부른다. 권한을 확인하지 않으므로 하드 삭제 트랜잭션 안에서만 부를 수 있다.
// 답변 하나를 지우는 순서와 첨부 처리는 답변 삭제(DeleteQuestionAnswerUseCase)와 같다
public interface PurgeQuestionRecordsUseCase {
  // 그 회원이 쓴 답변을 반려동물과 상관없이 모두 지운다. 질문 배정·진행은 남긴다 (#155-S14, Q8)
  void deleteWrittenBy(Long memberId);

  // 가족 없는 반려동물의 답변·질문 배정·진행 위치를 모두 지운다 (#155-S20)
  void deleteOfPet(Long petId);
}
