package com.pawmento.garden.adapter.out.question;

import com.pawmento.garden.application.port.out.LoadQuestionAnswerMemoryIdsPort;
import com.pawmento.garden.application.port.out.LoadQuestionAnswerMemoryPort;
import com.pawmento.garden.domain.GardenMemory;
import com.pawmento.garden.domain.GardenMemoryAttachment;
import com.pawmento.garden.domain.GardenMemoryType;
import com.pawmento.question.application.port.in.GetQuestionAnswerMemoryQuery;
import com.pawmento.question.application.port.in.GetQuestionAnswerMemoryUseCase;
import com.pawmento.question.application.port.in.ListQuestionAnswerMemoryIdsQuery;
import com.pawmento.question.application.port.in.ListQuestionAnswerMemoryIdsUseCase;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// question의 입력 포트만 부른다. 가족 접근 확인과 거절은 question이 답변 목록과 같게 한다
@Component
@RequiredArgsConstructor
class GardenQuestionAnswerMemoryAdapter
    implements LoadQuestionAnswerMemoryIdsPort, LoadQuestionAnswerMemoryPort {
  private final ListQuestionAnswerMemoryIdsUseCase ids;
  private final GetQuestionAnswerMemoryUseCase memories;

  @Override
  public List<Long> answerIds(Long memberId, Long petId) {
    return ids.list(new ListQuestionAnswerMemoryIdsQuery(memberId, petId)).answerIds();
  }

  @Override
  public Optional<GardenMemory> answer(Long memberId, Long petId, Long answerId) {
    return memories
        .get(new GetQuestionAnswerMemoryQuery(memberId, petId, answerId))
        .map(
            a ->
                GardenMemory.of(
                    GardenMemoryType.QUESTION_ANSWER,
                    a.answerId(),
                    a.mode(),
                    a.question(),
                    a.content(),
                    a.authorName(),
                    a.answeredDate(),
                    a.attachments().stream()
                        .map(
                            m ->
                                new GardenMemoryAttachment(m.assetId(), m.type(), m.thumbnail()))
                        .toList()));
  }
}
