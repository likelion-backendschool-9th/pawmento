package com.pawmento.diary.application.port.in;

import com.pawmento.diary.domain.DiaryEntry;
import java.time.*;

public record GetDiaryEntryResult(
    Long diaryId,
    Long petId,
    Long createdBy,
    Author author,
    String content,
    String title,
    LocalDate recordedDate,
    Instant createdAt,
    Instant updatedAt,
    Long version,
    java.util.List<DiaryAttachment> attachments,
    Location location) {
  public record Author(Long memberId, String displayName) {
    // 탈퇴 대기이거나 지워진 작성자의 표시 이름. 커뮤니티·질문 답변과 같은 문구다 (#155-R7)
    public static final String WITHDRAWN_NAME = "탈퇴한 회원입니다";
  }

  public record Location(
      String mode, Double latitude, Double longitude, String placeName, Long sourceAssetId) {}

  public GetDiaryEntryResult {
    attachments = java.util.List.copyOf(attachments);
  }

  public static GetDiaryEntryResult from(
      DiaryEntry e,
      java.util.List<DiaryAttachment> attachments,
      Long requester,
      boolean familySharingEnabled,
      boolean authorWithdrawn) {
    var original = e.getLocationIntent();
    Location location =
        original == null || (!familySharingEnabled && !e.getCreatedBy().equals(requester))
            ? null
            : new Location(
                original.mode().name(),
                original.latitude(),
                original.longitude(),
                original.placeName(),
                e.getCreatedBy().equals(requester) ? original.sourceAssetId() : null);
    return new GetDiaryEntryResult(
        e.getId(),
        e.getPetId(),
        e.getCreatedBy(),
        new Author(
            e.getCreatedBy(), authorWithdrawn ? Author.WITHDRAWN_NAME : e.getAuthorName().value()),
        e.getContent(),
        e.getTitle().value(),
        e.getRecordedDate(),
        e.getCreatedAt(),
        e.getUpdatedAt(),
        e.getVersion(),
        attachments,
        location);
  }
}
