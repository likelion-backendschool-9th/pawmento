package com.pawmento.diary.application.port.in;

import java.time.LocalDate;

// 정원 나비 모달의 미리보기 재료다. 위치는 넣지 않는다. thumbnailAssetId는 첫 사용 가능 이미지이고 없으면 null이다 (#692-R4)
public record GetDiaryMemoryResult(
    Long diaryId,
    String title,
    String content,
    String authorName,
    LocalDate recordedDate,
    Long thumbnailAssetId,
    boolean hasAudio) {}
