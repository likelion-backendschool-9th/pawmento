package com.pawmento.question.application.service;

import com.pawmento.question.application.port.in.*;
import com.pawmento.question.application.port.out.*;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetQuestionAnswerMemoryService implements GetQuestionAnswerMemoryUseCase {
  private final CheckQuestionPetAccessPort access;
  private final QuestionAnswerStorePort answers;
  private final QuestionAnswerAttachments attachments;

  @Override
  @Transactional(readOnly = true)
  public Optional<GetQuestionAnswerMemoryResult> get(GetQuestionAnswerMemoryQuery query) {
    access.currentMode(query.memberId(), query.petId());
    return answers.find(query.petId(), query.answerId()).map(a -> memory(attachments.one(a)));
  }

  // 작성자 이름은 상세와 같이 탈퇴한 작성자를 가린 값을 쓴다
  private static GetQuestionAnswerMemoryResult memory(QuestionAnswerResult answer) {
    var usable =
        answer.attachments().stream().filter(QuestionAnswerResult.Attachment::available).toList();
    Long thumbnail =
        usable.stream()
            .filter(a -> "IMAGE".equals(a.type()) && a.thumbnail())
            .map(QuestionAnswerResult.Attachment::assetId)
            .findFirst()
            .orElse(null);
    return new GetQuestionAnswerMemoryResult(
        answer.answerId(),
        answer.mode(),
        answer.question(),
        answer.content(),
        answer.author().displayName(),
        answer.answeredDate(),
        thumbnail,
        usable.stream().anyMatch(a -> "AUDIO".equals(a.type())));
  }
}
