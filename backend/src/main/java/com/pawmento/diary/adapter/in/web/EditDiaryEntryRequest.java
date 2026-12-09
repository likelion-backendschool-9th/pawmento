package com.pawmento.diary.adapter.in.web;

import com.pawmento.diary.application.port.in.DiaryLocationChange;
import com.pawmento.diary.application.port.in.DiaryTitleChange;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

// 생략한 필드는 그대로 두고, 명시적 null은 400이다(StrictJson, docs/diary/title.md). version은 꼭 보낸다
public record EditDiaryEntryRequest(
    @JsonDeserialize(using = StrictJson.class) String content,
    @JsonDeserialize(using = StrictJson.class) String title,
    @JsonDeserialize(using = StrictJson.class) LocalDate recordedDate,
    @NotNull(message = DiaryRequestValues.MESSAGE)
        @PositiveOrZero(message = DiaryRequestValues.MESSAGE)
        @JsonDeserialize(using = StrictJson.class)
        Long version,
    @JsonDeserialize(using = StrictJson.class) List<Long> attachmentIds,
    @Valid @JsonDeserialize(using = StrictJson.class) DiaryLocationRequest location,
    @JsonDeserialize(using = StrictJson.class) String locationShareToken,
    @JsonDeserialize(using = StrictJson.class) String locationWriteProof,
    @Valid @JsonDeserialize(using = StrictJson.class) DiaryLocationShareCandidateRequest locationShareCandidate,
    // 아래 세 필드는 받는 값이 아니다. 작성자 위조를 막으려고 두었고, 값이 오면 명시적 null이어도 400이다
    @Null(message = DiaryRequestValues.MESSAGE) @JsonDeserialize(using = StrictJson.class) Object author,
    @Null(message = DiaryRequestValues.MESSAGE) @JsonDeserialize(using = StrictJson.class)
        Object authorNameSnapshot,
    @Null(message = DiaryRequestValues.MESSAGE) @JsonDeserialize(using = StrictJson.class)
        Object displayName) {

  DiaryWriteFeatures features() {
    return new DiaryWriteFeatures(
        attachmentIds, location == null ? DiaryLocationChange.keep() : location.change(),
        null, locationShareToken,
        locationShareCandidate == null ? null : locationShareCandidate.candidate(), locationWriteProof);
  }

  DiaryTitleChange titleChange() {
    return title == null ? DiaryTitleChange.keep() : DiaryTitleChange.replace(title);
  }
}
