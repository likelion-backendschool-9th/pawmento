package com.pawmento.question.adapter.in.web;

import static com.pawmento.question.adapter.in.web.exception.InvalidQuestionRequestException.MESSAGE;

import com.pawmento.global.web.RejectUnknownJsonKeys;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

// 관리자 질문 수정. 내용과 사용 여부 중 하나 이상을 보내고 version은 꼭 보낸다. 받지 않는 키는 400으로 거절한다(@RejectUnknownJsonKeys) (#675)
@RejectUnknownJsonKeys
record UpdateAdminQuestionRequest(
    @JsonDeserialize(using = StrictJson.class) String content,
    @JsonDeserialize(using = StrictJson.class) Boolean enabled,
    @NotNull(message = MESSAGE)
        @PositiveOrZero(message = MESSAGE)
        @JsonDeserialize(using = StrictJson.class)
        Long version) {

  @AssertTrue(message = MESSAGE)
  boolean isChangeProvided() {
    return content != null || enabled != null;
  }
}
