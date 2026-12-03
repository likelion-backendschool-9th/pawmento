package com.pawmento.postcard.application.port.in;

// 회원 하드 삭제(#155-R6, #511)가 부른다. 권한을 확인하지 않으므로 하드 삭제 트랜잭션 안에서만 부를 수 있다.
// 행만 지운다. 엽서 그림·복사한 원본 사진은 커밋 뒤 기존 파일 정리 작업(CleanupPostcardFilesUseCase)이 지운다
public interface PurgePostcardsUseCase {
  // 그 회원이 만든 엽서를 반려동물과 상관없이 모두 지우고, 그 회원의 하루 사용량도 지운다.
  // 전체 하루 횟수(postcard_daily_total)는 남긴다 (#155-S36, Q10)
  void deleteWrittenBy(Long memberId);

  // 가족 없는 반려동물의 엽서를 만든 사람과 상관없이 모두 지운다 (#155-S36, #155-S20)
  void deleteOfPet(Long petId);
}
