package com.pawmento.question.application.port.in;

import java.time.LocalDate;
import java.util.List;

// 정원 나비 모달의 미리보기 재료다. question은 배정 당시 질문 스냅샷이다. attachments는 사용 가능한 첨부만 첨부 순서대로
// 담고, 썸네일과 음성 유무는 garden이 고른다 (#692-R4)
public record GetQuestionAnswerMemoryResult(
    Long answerId,
    String mode,
    String question,
    String content,
    String authorName,
    LocalDate answeredDate,
    List<Attachment> attachments) {
  public GetQuestionAnswerMemoryResult {
    attachments = List.copyOf(attachments);
  }

  public record Attachment(Long assetId, String type, boolean thumbnail) {}
}
