package com.pawmento.media.application.port.in;

import com.pawmento.media.application.port.in.ListMediaLocationErasureTargetsUseCase.Target;

/** 공통 철회 조정자가 호출하는 내부 명령. 새 공개 API나 전체 완료 판정이 아니다. */
public interface EraseMediaLocationUseCase {
  enum Result { ERASED, CLEANED, CLEANUP_PENDING, STALE, ABSENT, NOT_REVOKED }

  // 호출자의 트랜잭션에서 후보/동의/작업 큐를 원자적으로 변경한다.
  // STALE은 상한/원 업로더를 유지해 다시 확인해야 하며 완료로 넘기지 않는다.
  // ERASED는 후보 DB 파기만 의미한다. 연결된 일기·핀 파기는 별도 diary 입력 포트를 호출한다.
  Result erase(Target target);

  // erase 커밋 후 최신 대상을 다시 조회해 별도 트랜잭션에서 호출한다.
  // 수신/검증 중이면 파일을 건드리지 않고 대기한다. 원본 업로드와 그 자산의 검증 작업 폴더를 지우며 서비스본은 보존한다.
  // 어느 자산 것인지 모르는 옛 작업 폴더가 남았으면 CLEANUP_PENDING이다(고아 파일 정리 뒤 CLEANED, #875 리뷰).
  Result cleanOriginal(Target target);
}
