package com.pawmento.admin.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Map;

// 첫 기록 집계에 쓰는 기록 도메인 하나(일기 또는 질문 답변)의 조회다 (#751-R2, #802)
public interface LoadRecordSourcePort {
  /** 저장 시각이 [from, toExclusive)인 기록의 작성자 id */
  List<Long> authorsSavedBetween(Instant from, Instant toExclusive);

  /** 작성자마다 남아 있는 기록 중 가장 이른 저장 시각. 기록이 없는 작성자는 빠진다 */
  Map<Long, Instant> firstSavedAt(List<Long> memberIds);
}
