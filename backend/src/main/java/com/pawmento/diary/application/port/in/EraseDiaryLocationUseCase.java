package com.pawmento.diary.application.port.in;

/** 내부 단위 파기. 공통 철회 수락·회원 게이트·미디어/산책/확인자료 완료 판정을 대신하지 않는다. */
public interface EraseDiaryLocationUseCase {
  enum Result { ERASED, ALREADY_EMPTY, STALE }

  // 호출자가 트랜잭션을 시작해야 한다. STALE은 완료가 아니라 작업 범위/세대 재확인이 필요한 상태다.
  Result erase(DiaryLocationErasureTarget target);
}
