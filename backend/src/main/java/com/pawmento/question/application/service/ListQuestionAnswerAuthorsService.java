package com.pawmento.question.application.service;

import com.pawmento.question.application.port.in.ListQuestionAnswerAuthorsQuery;
import com.pawmento.question.application.port.in.ListQuestionAnswerAuthorsResult;
import com.pawmento.question.application.port.in.ListQuestionAnswerAuthorsUseCase;
import com.pawmento.question.application.port.out.LoadQuestionAnswerAuthorsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListQuestionAnswerAuthorsService implements ListQuestionAnswerAuthorsUseCase {
  private final LoadQuestionAnswerAuthorsPort authors;

  @Override
  @Transactional(readOnly = true)
  public ListQuestionAnswerAuthorsResult list(ListQuestionAnswerAuthorsQuery query) {
    return new ListQuestionAnswerAuthorsResult(
        authors.authorsAnsweredBetween(query.from(), query.toExclusive()));
  }
}
