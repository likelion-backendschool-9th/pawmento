package com.pawmento.diary.application.port.out;

import java.time.Instant;
import java.util.List;

public interface LoadDiaryAuthorsPort {
  /** 저장 시각(createdAt)이 [from, toExclusive)인 일기의 작성자 id를 중복 없이 오름차순으로 읽는다. 수정 시각은 보지 않는다. */
  List<Long> authorsCreatedBetween(Instant from, Instant toExclusive);
}
