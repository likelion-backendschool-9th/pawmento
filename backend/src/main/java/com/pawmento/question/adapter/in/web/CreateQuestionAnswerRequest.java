package com.pawmento.question.adapter.in.web;

import static com.pawmento.question.adapter.in.web.exception.InvalidQuestionRequestException.MESSAGE;

import com.pawmento.global.web.RejectUnknownJsonKeys;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

// 질문 답변 작성. 본문은 꼭 보내고 첨부는 생략할 수 있다. 받지 않는 키(version 포함)는 400이다 (#675)
@RejectUnknownJsonKeys
record CreateQuestionAnswerRequest(
    @NotNull(message = MESSAGE) @JsonDeserialize(using = StrictJson.class) String content,
    @JsonDeserialize(using = StrictJson.class)
        List<@Positive(message = MESSAGE) Long> attachmentIds) {
}
