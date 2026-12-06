package com.pawmento.diary.application.port.in;

// 관리자 첫 기록 집계의 작성자 후보를 모은다. 권한은 부르는 쪽(관리자)이 먼저 확인한다 (#802)
public interface ListDiaryAuthorsUseCase {
  ListDiaryAuthorsResult list(ListDiaryAuthorsQuery query);
}
