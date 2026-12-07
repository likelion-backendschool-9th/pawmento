package com.pawmento.question.adapter.in.web;

import static com.pawmento.question.adapter.in.web.exception.InvalidQuestionRequestException.MESSAGE;

import com.pawmento.global.web.RejectUnknownJsonKeys;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.annotation.JsonDeserialize;

// 관리자 질문 등록. 받지 않는 키는 400으로 거절한다(@RejectUnknownJsonKeys). 모드 형식(ACTIVE·GARDEN)은 여기서, 내용 규칙은 도메인이 본다 (#675)
@RejectUnknownJsonKeys
record CreateAdminQuestionRequest(
    @NotNull(message = MESSAGE)
        @Pattern(regexp = "ACTIVE|GARDEN", message = MESSAGE)
        @JsonDeserialize(using = StrictJson.class)
        String mode,
    @NotNull(message = MESSAGE) @JsonDeserialize(using = StrictJson.class) String content) {
}
