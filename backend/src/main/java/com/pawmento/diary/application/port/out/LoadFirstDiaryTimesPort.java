package com.pawmento.diary.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public interface LoadFirstDiaryTimesPort {
  /** 작성자마다 남아 있는 일기 중 가장 이른 저장 시각을 읽는다. 일기가 없는 작성자는 결과에 없다. */
  Map<Long, Instant> firstCreatedAt(List<Long> memberIds);
}
