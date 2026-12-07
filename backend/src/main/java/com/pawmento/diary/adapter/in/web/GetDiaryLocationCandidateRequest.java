package com.pawmento.diary.adapter.in.web;

import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

// 사진 위치 후보 조회. 수정 화면이면 diaryId와 version을 함께 보낸다. 첨부 개수·id·중복은 DiaryWriteFeatures가 확인한다
public record GetDiaryLocationCandidateRequest(
    @JsonDeserialize(using = StrictJson.class) List<Long> attachmentIds,
    @Positive(message = DiaryRequestValues.MESSAGE) @JsonDeserialize(using = StrictJson.class)
        Long diaryId,
    @PositiveOrZero(message = DiaryRequestValues.MESSAGE) @JsonDeserialize(using = StrictJson.class)
        Long version) {}
