package com.pawmento.question.application.service;

import com.pawmento.question.application.exception.QuestionPoolEmptyException;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptCommand;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptResult;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptUseCase;
import com.pawmento.question.application.port.out.CheckQuestionPetWriteAccessPort;
import com.pawmento.question.application.port.out.LoadActiveQuestionsPort;
import com.pawmento.question.application.port.out.QuestionProgressStorePort;
import com.pawmento.question.application.port.out.SelectQuestionPort;
import com.pawmento.question.domain.QuestionPrompt;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EnsureCurrentQuestionPromptService implements EnsureCurrentQuestionPromptUseCase {
  private final CheckQuestionPetWriteAccessPort access;
  private final QuestionProgressStorePort store;
  private final LoadActiveQuestionsPort questions;
  private final SelectQuestionPort selection;
  private final Clock clock;

  @Override
  @Transactional
  public EnsureCurrentQuestionPromptResult ensure(EnsureCurrentQuestionPromptCommand command) {
    var mode = access.currentModeForWrite(command.memberId(), command.petId());
    var progress = store.lock(command.petId(), mode);
    if (progress.getCurrentPromptId() != null) {
      var current = store.loadPrompt(progress.getCurrentPromptId());
      progress.requireCurrent(current);
      return new EnsureCurrentQuestionPromptResult(
          false, CurrentQuestionPromptValues.result(command.petId(), mode, current));
    }
    var latest = store.findLatest(command.petId(), mode).orElse(null);
    if (latest != null && CurrentQuestionPromptValues.completedToday(latest, clock)) {
      return new EnsureCurrentQuestionPromptResult(
          false, CurrentQuestionPromptValues.result(command.petId(), mode, latest));
    }
    var candidates =
        progress.candidates(
            questions.loadByMode(mode), latest == null ? null : latest.getQuestionId());
    if (candidates.isEmpty()) throw new QuestionPoolEmptyException();
    var selected = selection.select(candidates);
    var chosen =
        candidates.stream()
            .filter(candidate -> selected != null && candidate.getId().equals(selected.getId()))
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("선택기가 질문 풀 밖의 질문을 반환했습니다."));
    var prompt =
        QuestionPrompt.assign(
            command.petId(), mode, chosen, progress.getNextSequence(), clock.instant());
    var id = store.savePrompt(prompt);
    progress.assigned(id);
    store.saveProgress(progress);
    var saved =
        QuestionPrompt.restore(
            id,
            prompt.getPetId(),
            mode,
            prompt.getQuestionId(),
            prompt.getQuestionSnapshot(),
            prompt.getSequence(),
            prompt.getAssignedAt());
    return new EnsureCurrentQuestionPromptResult(
        true, CurrentQuestionPromptValues.result(command.petId(), mode, saved));
  }
}
