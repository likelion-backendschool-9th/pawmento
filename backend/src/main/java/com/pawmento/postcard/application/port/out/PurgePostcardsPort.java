package com.pawmento.postcard.application.port.out;

// 하드 삭제가 엽서 행과 회원의 하루 사용량을 지운다. DeletePostcardPort는 한 장씩 지우고 파일까지 지우는 흐름이라 따로 둔다
public interface PurgePostcardsPort {
  // 그 회원이 만든 엽서를 지운다
  void deleteWrittenBy(Long memberId);

  void deleteUsageOf(Long memberId);

  void deleteOfPet(Long petId);
}
