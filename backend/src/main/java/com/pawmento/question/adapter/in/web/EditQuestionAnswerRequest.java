package com.pawmento.question.adapter.in.web;

import static com.pawmento.question.adapter.in.web.exception.InvalidQuestionRequestException.MESSAGE;

import com.pawmento.global.web.RejectUnknownJsonKeys;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

// 질문 답변 수정. 생략한 본문·첨부는 그대로 두고 version은 꼭 보낸다. 받지 않는 키는 400으로 거절한다(@RejectUnknownJsonKeys) (#675)
@RejectUnknownJsonKeys
record EditQuestionAnswerRequest(
    @JsonDeserialize(using = StrictJson.class) String content,
    @NotNull(message = MESSAGE)
        @PositiveOrZero(message = MESSAGE)
        @JsonDeserialize(using = StrictJson.class)
        Long version,
    @JsonDeserialize(using = StrictJson.class)
        List<@Positive(message = MESSAGE) Long> attachmentIds) {
}
