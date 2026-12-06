package com.pawmento.question.application.service;

import com.pawmento.question.application.port.in.FindFirstQuestionAnswerTimesQuery;
import com.pawmento.question.application.port.in.FindFirstQuestionAnswerTimesResult;
import com.pawmento.question.application.port.in.FindFirstQuestionAnswerTimesUseCase;
import com.pawmento.question.application.port.out.LoadFirstQuestionAnswerTimesPort;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FindFirstQuestionAnswerTimesService implements FindFirstQuestionAnswerTimesUseCase {
  private final LoadFirstQuestionAnswerTimesPort times;

  @Override
  @Transactional(readOnly = true)
  public FindFirstQuestionAnswerTimesResult find(FindFirstQuestionAnswerTimesQuery query) {
    if (query.memberIds().isEmpty()) return new FindFirstQuestionAnswerTimesResult(List.of());
    return new FindFirstQuestionAnswerTimesResult(
        times.firstAnsweredAt(query.memberIds()).entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(
                entry ->
                    new FindFirstQuestionAnswerTimesResult.Author(entry.getKey(), entry.getValue()))
            .toList());
  }
}
