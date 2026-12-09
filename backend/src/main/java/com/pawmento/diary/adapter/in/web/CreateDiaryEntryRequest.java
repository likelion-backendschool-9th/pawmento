package com.pawmento.diary.adapter.in.web;

import com.pawmento.diary.application.port.in.DiaryLocationChange;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

// 필드는 JSON에 온 타입 그대로만 받고, 명시적 null은 400이다(StrictJson). 내용은 생략할 수 있다(첨부만 있는 일기).
// 첨부 개수·id·중복은 DiaryWriteFeatures, 제목·내용·날짜 규칙은 도메인이 확인한다
public record CreateDiaryEntryRequest(
    @JsonDeserialize(using = StrictJson.class) String content,
    @JsonDeserialize(using = StrictJson.class) String title,
    @NotNull(message = DiaryRequestValues.MESSAGE) @JsonDeserialize(using = StrictJson.class)
        LocalDate recordedDate,
    @JsonDeserialize(using = StrictJson.class) List<Long> attachmentIds,
    @Valid @JsonDeserialize(using = StrictJson.class) DiaryLocationRequest location,
    @JsonDeserialize(using = StrictJson.class) String locationShareToken,
    @JsonDeserialize(using = StrictJson.class) String locationWriteProof,
    @Valid @JsonDeserialize(using = StrictJson.class) DiaryLocationShareCandidateRequest locationShareCandidate,
    // 아래 세 필드는 받는 값이 아니다. 작성자 위조를 막으려고 두었고, 값이 오면 명시적 null이어도 400이다.
    // 작성자는 로그인 회원으로 정하고 이름은 서버가 회원 정보에서 저장한다.
    // createdBy는 이 PR 전부터 body로 와도 무시하는 계약(#32-S2)이라 거절 대상에 넣지 않았다.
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
}
