package com.pawmento.diary.application.port.in;

/** 회원 게이트/철회 세대가 확정된 내부 작업자가 사용한다. 가족 접근 목록으로 범위를 줄이지 않는다.
 * 사진 기준 조회는 공통 작업자가 미디어 입력 포트로 확정한 본인 자산마다 수행한다.
 * 현재 자산의 소유주/동의 세대 검증과 완료 전 재동의 차단은 호출자의 책임이다. */
public interface ListDiaryLocationErasureTargetsUseCase {
  // nextCursor로 진행한다. hasMore=false는 조회 종료이며 unresolved는 별도 보존·재확인해야 한다.
  DiaryLocationErasurePage list(ListDiaryLocationErasureTargetsQuery query);
}
