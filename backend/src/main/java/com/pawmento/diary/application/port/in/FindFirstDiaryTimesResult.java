package com.pawmento.diary.application.port.in;

import java.time.Instant;
import java.util.List;

// 작성자마다 남아 있는 일기 중 가장 이른 저장 시각(createdAt)이다. 일기가 없는 작성자는 빠진다.
// 회원 id 오름차순이다 (#802-S2·S3)
public record FindFirstDiaryTimesResult(List<Author> authors) {
  public FindFirstDiaryTimesResult {
    authors = List.copyOf(authors);
  }

  public record Author(Long memberId, Instant firstSavedAt) {}
}
