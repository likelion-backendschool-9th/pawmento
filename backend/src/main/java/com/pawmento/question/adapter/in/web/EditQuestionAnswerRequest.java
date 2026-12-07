package com.pawmento.question.adapter.in.web;

import static com.pawmento.question.adapter.in.web.exception.InvalidQuestionRequestException.MESSAGE;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.annotation.JsonDeserialize;

// 질문 답변 수정. 생략한 본문·첨부는 그대로 두고 version은 꼭 보낸다. 받지 않는 키는 unknownKeys에 모아 400으로 거절한다(Jackson 3은 모르는 키를 기본으로 무시한다) (#675)
record EditQuestionAnswerRequest(
    @JsonDeserialize(using = StrictJson.class) String content,
    @NotNull(message = MESSAGE)
        @PositiveOrZero(message = MESSAGE)
        @JsonDeserialize(using = StrictJson.class)
        Long version,
    @JsonDeserialize(using = StrictJson.class)
        List<@Positive(message = MESSAGE) Long> attachmentIds,
    // 받지 않는 키. 하나라도 있으면 400이다
    @JsonAnySetter Map<String, Object> unknownKeys) {

  @AssertTrue(message = MESSAGE)
  boolean isKnownKeysOnly() {
    return unknownKeys == null || unknownKeys.isEmpty();
  }
}
