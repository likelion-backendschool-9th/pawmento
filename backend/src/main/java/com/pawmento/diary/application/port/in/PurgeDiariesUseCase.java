package com.pawmento.diary.application.port.in;

// 회원 하드 삭제(#155-R6, #511)가 부른다. 권한을 확인하지 않으므로 하드 삭제 트랜잭션 안에서만 부를 수 있다.
// 지우는 순서와 첨부·지도 핀 처리는 다이어리 한 개 삭제(DeleteDiaryEntryUseCase)와 같다
public interface PurgeDiariesUseCase {
  // 그 회원이 쓴 다이어리를 반려동물과 상관없이 모두 지운다 (#155-S14)
  void deleteWrittenBy(Long memberId);

  // 가족 없는 반려동물의 다이어리를 작성자와 상관없이 모두 지운다 (#155-S20)
  void deleteOfPet(Long petId);
}
