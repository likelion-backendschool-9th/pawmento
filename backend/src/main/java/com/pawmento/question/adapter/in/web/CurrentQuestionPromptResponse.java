package com.pawmento.question.adapter.in.web;

import com.pawmento.question.application.port.in.CurrentQuestionPromptResult;
import java.time.Instant;

record CurrentQuestionPromptResponse(Long petId, String mode, Prompt prompt) {
  static CurrentQuestionPromptResponse from(CurrentQuestionPromptResult result) {
    var prompt = result.prompt();
    return new CurrentQuestionPromptResponse(
        result.petId(),
        result.mode(),
        prompt == null
            ? null
            : new Prompt(
                prompt.promptId(),
                prompt.questionId(),
                prompt.question(),
                prompt.sequence(),
                prompt.assignedAt()));
  }

  record Prompt(Long promptId, Long questionId, String question, long sequence, Instant assignedAt) {}
}
