package com.pawmento.diary.application.port.in;

// 관리자 첫 기록 집계가 작성자별 최초 일기 저장 시각을 받는다. 권한은 부르는 쪽(관리자)이 먼저 확인한다 (#802)
public interface FindFirstDiaryTimesUseCase {
  FindFirstDiaryTimesResult find(FindFirstDiaryTimesQuery query);
}
