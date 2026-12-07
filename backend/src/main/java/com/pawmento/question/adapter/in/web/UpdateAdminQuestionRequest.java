package com.pawmento.question.adapter.in.web;

import static com.pawmento.question.adapter.in.web.exception.InvalidQuestionRequestException.MESSAGE;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.Map;
import tools.jackson.databind.annotation.JsonDeserialize;

// 관리자 질문 수정. 내용과 사용 여부 중 하나 이상을 보내고 version은 꼭 보낸다. 받지 않는 키는 unknownKeys에 모아 400으로 거절한다(Jackson 3은 모르는 키를 기본으로 무시한다) (#675)
record UpdateAdminQuestionRequest(
    @JsonDeserialize(using = StrictJson.class) String content,
    @JsonDeserialize(using = StrictJson.class) Boolean enabled,
    @NotNull(message = MESSAGE)
        @PositiveOrZero(message = MESSAGE)
        @JsonDeserialize(using = StrictJson.class)
        Long version,
    // 받지 않는 키. 하나라도 있으면 400이다
    @JsonAnySetter Map<String, Object> unknownKeys) {

  @AssertTrue(message = MESSAGE)
  boolean isChangeProvided() {
    return content != null || enabled != null;
  }

  @AssertTrue(message = MESSAGE)
  boolean isKnownKeysOnly() {
    return unknownKeys == null || unknownKeys.isEmpty();
  }
}
