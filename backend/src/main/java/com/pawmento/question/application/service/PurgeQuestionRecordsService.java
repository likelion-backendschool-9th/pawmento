package com.pawmento.question.application.service;

import com.pawmento.question.application.port.in.*;
import com.pawmento.question.application.port.out.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PurgeQuestionRecordsService implements PurgeQuestionRecordsUseCase {
  private final QuestionPurgePort purge;
  private final QuestionAnswerStorePort answers;
  private final QuestionAttachmentsPort links;
  private final QuestionMediaPort media;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void deleteWrittenBy(Long memberId) {
    purge.answersWrittenBy(memberId).forEach(this::deleteAnswer);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void deleteOfPet(Long petId) {
    purge.answersOfPet(petId).forEach(this::deleteAnswer);
    purge.deletePetQuestions(petId);
  }

  // DeleteQuestionAnswerService와 같은 순서로 지운다. 권한·버전 확인은 하지 않는다.
  // 첨부 참조는 작성자 이름으로 푼다. 이미 연결된 첨부는 올린 사람을 다시 확인하지 않는다(MediaReferenceOwnership)
  private void deleteAnswer(QuestionPurgePort.AnswerKey key) {
    var answer = answers.lock(key.petId(), key.answerId()).orElse(null);
    if (answer == null) return; // 찾은 뒤 잠그기 전에 이미 지워졌다
    var previous = links.find(answer.getId());
    if (!previous.isEmpty()) {
      media.lock(answer.getAuthorMemberId(), key.petId(), previous, List.of());
      links.replace(answer.getId(), List.of());
      media.change(answer.getAuthorMemberId(), key.petId(), previous, List.of());
    }
    answers.delete(answer);
  }
}
