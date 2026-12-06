package com.pawmento.admin.adapter.out.record;

import com.pawmento.admin.application.port.out.LoadRecordSourcePort;
import com.pawmento.question.application.port.in.FindFirstQuestionAnswerTimesQuery;
import com.pawmento.question.application.port.in.FindFirstQuestionAnswerTimesResult;
import com.pawmento.question.application.port.in.FindFirstQuestionAnswerTimesUseCase;
import com.pawmento.question.application.port.in.ListQuestionAnswerAuthorsQuery;
import com.pawmento.question.application.port.in.ListQuestionAnswerAuthorsUseCase;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 질문 답변(일상·정원 모두)의 작성자와 최초 저장 시각은 question 입력 포트로 읽는다 (#802)
@Component
@RequiredArgsConstructor
class QuestionAnswerRecordSourceAdapter implements LoadRecordSourcePort {
  private final ListQuestionAnswerAuthorsUseCase authors;
  private final FindFirstQuestionAnswerTimesUseCase firstTimes;

  public List<Long> authorsSavedBetween(Instant from, Instant toExclusive) {
    return authors.list(new ListQuestionAnswerAuthorsQuery(from, toExclusive)).memberIds();
  }

  public Map<Long, Instant> firstSavedAt(List<Long> memberIds) {
    return firstTimes.find(new FindFirstQuestionAnswerTimesQuery(memberIds)).authors().stream()
        .collect(Collectors.toMap(
            FindFirstQuestionAnswerTimesResult.Author::memberId,
            FindFirstQuestionAnswerTimesResult.Author::firstSavedAt));
  }
}
