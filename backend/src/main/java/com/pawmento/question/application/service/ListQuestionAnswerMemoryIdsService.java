package com.pawmento.question.application.service;

import com.pawmento.question.application.port.in.*;
import com.pawmento.question.application.port.out.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListQuestionAnswerMemoryIdsService implements ListQuestionAnswerMemoryIdsUseCase {
  private final CheckQuestionPetAccessPort access;
  private final LoadQuestionAnswerIdsPort ids;

  @Override
  @Transactional(readOnly = true)
  public ListQuestionAnswerMemoryIdsResult list(ListQuestionAnswerMemoryIdsQuery query) {
    access.currentMode(query.memberId(), query.petId());
    return new ListQuestionAnswerMemoryIdsResult(ids.answerIds(query.petId()));
  }
}
