package com.pawmento.map.application.port.in;

/** 회원 하드 삭제 트랜잭션에 참여하는 검색 카운터 정리. */
public interface PurgeLocationSearchBudgetsUseCase {
  void deleteWrittenBy(Long memberId);
}
