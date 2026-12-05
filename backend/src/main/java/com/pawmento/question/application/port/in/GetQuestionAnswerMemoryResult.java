package com.pawmento.question.application.port.in;

import java.time.LocalDate;

// 정원 나비 모달의 미리보기 재료다. question은 배정 당시 질문 스냅샷이고, thumbnailAssetId는 첫 사용 가능 이미지이며 없으면
// null이다 (#692-R4)
public record GetQuestionAnswerMemoryResult(
    Long answerId,
    String mode,
    String question,
    String content,
    String authorName,
    LocalDate answeredDate,
    Long thumbnailAssetId,
    boolean hasAudio) {}
