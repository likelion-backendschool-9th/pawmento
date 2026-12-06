package com.pawmento.admin.adapter.out.record;

import com.pawmento.admin.application.port.out.LoadRecordSourcePort;
import com.pawmento.diary.application.port.in.FindFirstDiaryTimesQuery;
import com.pawmento.diary.application.port.in.FindFirstDiaryTimesResult;
import com.pawmento.diary.application.port.in.FindFirstDiaryTimesUseCase;
import com.pawmento.diary.application.port.in.ListDiaryAuthorsQuery;
import com.pawmento.diary.application.port.in.ListDiaryAuthorsUseCase;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 일기의 작성자와 최초 저장 시각은 diary 입력 포트로 읽는다 (#802)
@Component
@RequiredArgsConstructor
class DiaryRecordSourceAdapter implements LoadRecordSourcePort {
  private final ListDiaryAuthorsUseCase authors;
  private final FindFirstDiaryTimesUseCase firstTimes;

  public List<Long> authorsSavedBetween(Instant from, Instant toExclusive) {
    return authors.list(new ListDiaryAuthorsQuery(from, toExclusive)).memberIds();
  }

  public Map<Long, Instant> firstSavedAt(List<Long> memberIds) {
    return firstTimes.find(new FindFirstDiaryTimesQuery(memberIds)).authors().stream()
        .collect(Collectors.toMap(FindFirstDiaryTimesResult.Author::memberId, FindFirstDiaryTimesResult.Author::firstSavedAt));
  }
}
