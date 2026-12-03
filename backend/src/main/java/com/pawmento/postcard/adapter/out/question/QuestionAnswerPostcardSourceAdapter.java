package com.pawmento.postcard.adapter.out.question;

import com.pawmento.global.exception.ResourceNotFoundException;
import com.pawmento.postcard.adapter.out.storage.PostcardThumbnail;
import com.pawmento.postcard.application.port.out.LoadPostcardSourcePort;
import com.pawmento.postcard.application.port.out.PostcardSource;
import com.pawmento.postcard.domain.PostcardSourceKind;
import com.pawmento.question.application.port.in.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class QuestionAnswerPostcardSourceAdapter implements LoadPostcardSourcePort {
  private final GetQuestionAnswerUseCase answers;
  private final GetQuestionFileUseCase files;

  @Override
  public PostcardSourceKind kind() {
    return PostcardSourceKind.QUESTION_ANSWER;
  }

  @Override
  public PostcardSource load(Long memberId, Long petId, Long sourceId) {
    var answer = answers.get(new GetQuestionAnswerQuery(memberId, petId, sourceId));
    if (!memberId.equals(answer.author().memberId())) throw new AnswerNotFoundException();
    Long photo = answer.attachments().stream()
        .filter(a -> "IMAGE".equals(a.type()) && a.available() && a.thumbnail())
        .map(QuestionAnswerResult.Attachment::assetId)
        .findFirst()
        .orElse(null);
    return new PostcardSource(answer.question(), answer.content(), photo);
  }

  @Override
  public byte[] photo(Long memberId, Long petId, Long sourceId, Long assetId) {
    var file = files.get(new GetQuestionFileQuery(memberId, petId, sourceId, assetId, true));
    return PostcardThumbnail.read(file.content().get());
  }

  private static final class AnswerNotFoundException extends ResourceNotFoundException {
    private AnswerNotFoundException() {
      super("해당 아이의 질문 또는 답변을 찾을 수 없어요.");
    }
  }
}
