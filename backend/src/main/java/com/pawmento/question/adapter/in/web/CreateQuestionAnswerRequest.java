package com.pawmento.question.adapter.in.web;

import static com.pawmento.question.adapter.in.web.exception.InvalidQuestionRequestException.MESSAGE;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.annotation.JsonDeserialize;

// 질문 답변 작성. 본문은 꼭 보내고 첨부는 생략할 수 있다. 받지 않는 키(version 포함)는 400이다 (#675)
record CreateQuestionAnswerRequest(
    @NotNull(message = MESSAGE) @JsonDeserialize(using = StrictJson.class) String content,
    @JsonDeserialize(using = StrictJson.class)
        List<@Positive(message = MESSAGE) Long> attachmentIds,
    // 받지 않는 키. 하나라도 있으면 400이다
    @JsonAnySetter Map<String, Object> unknownKeys) {

  @AssertTrue(message = MESSAGE)
  boolean isKnownKeysOnly() {
    return unknownKeys == null || unknownKeys.isEmpty();
  }
}
