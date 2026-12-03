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

  // DeleteQuestionAnswerService와 같은 순서(잠금 → 첨부 잠금 → 연결 삭제 → 참조 해제 → 답변 삭제)로 지운다.
  // 도메인으로 복원하지 않고 잠근 행의 값만 쓴다. 저장 값이 어긋난 답변도 멈추지 않고 지운다 (#542 리뷰).
  // 첨부 참조는 작성자 이름으로 푼다. 이미 연결된 첨부는 올린 사람을 다시 확인하지 않는다(MediaReferenceOwnership)
  private void deleteAnswer(Long answerId) {
    var target = purge.lockForPurge(answerId).orElse(null);
    if (target == null) return; // 찾은 뒤 잠그기 전에 이미 지워졌다
    var previous = links.find(answerId);
    if (!previous.isEmpty()) {
      media.lock(target.authorMemberId(), target.petId(), previous, List.of());
      links.replace(answerId, List.of());
      media.change(target.authorMemberId(), target.petId(), previous, List.of());
    }
    purge.deleteAnswer(answerId);
  }
}
