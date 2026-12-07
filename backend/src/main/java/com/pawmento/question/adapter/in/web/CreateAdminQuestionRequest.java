package com.pawmento.question.adapter.in.web;

import static com.pawmento.question.adapter.in.web.exception.InvalidQuestionRequestException.MESSAGE;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.Map;
import tools.jackson.databind.annotation.JsonDeserialize;

// 관리자 질문 등록. 받지 않는 키는 unknownKeys에 모아 400으로 거절한다(Jackson 3은 모르는 키를 기본으로 무시한다). 모드 형식(ACTIVE·GARDEN)은 여기서, 내용 규칙은 도메인이 본다 (#675)
record CreateAdminQuestionRequest(
    @NotNull(message = MESSAGE)
        @Pattern(regexp = "ACTIVE|GARDEN", message = MESSAGE)
        @JsonDeserialize(using = StrictJson.class)
        String mode,
    @NotNull(message = MESSAGE) @JsonDeserialize(using = StrictJson.class) String content,
    // 받지 않는 키. 하나라도 있으면 400이다
    @JsonAnySetter Map<String, Object> unknownKeys) {

  @AssertTrue(message = MESSAGE)
  boolean isKnownKeysOnly() {
    return unknownKeys == null || unknownKeys.isEmpty();
  }
}
