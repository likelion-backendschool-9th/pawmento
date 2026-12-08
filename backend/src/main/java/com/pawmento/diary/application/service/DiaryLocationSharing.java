package com.pawmento.diary.application.service;

import com.pawmento.diary.application.exception.DiaryLocationShareConflictException;
import com.pawmento.diary.application.port.in.DiaryLocationSharePreview.Recipient;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.diary.domain.DiaryLocationIntent;
import com.pawmento.diary.application.port.out.CheckDiaryFamilyLocationSharingPort;
import com.pawmento.diary.application.port.out.ConsumeDiaryLocationSharePreviewPort;
import com.pawmento.diary.application.port.out.LoadDiaryLocationShareRecipientsPort;
import com.pawmento.diary.application.port.out.ReplaceDiaryLocationSharesPort;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DiaryLocationSharing {
  private final CheckDiaryFamilyLocationSharingPort feature;
  private final ConsumeDiaryLocationSharePreviewPort previews;
  private final ReplaceDiaryLocationSharesPort shares;
  private final LoadDiaryLocationShareRecipientsPort family;
  private final Clock clock;

  void requireConfirmedLocation(DiaryWriteFeatures features, DiaryLocationIntent intent) {
    String token = features.locationShareToken();
    if (token == null || token.isEmpty()) return;
    if (intent == null || !intent.hasCoordinates()) throw new DiaryLocationShareConflictException();
    if (intent.mode() != DiaryLocationIntent.Mode.AUTO) return;

    var confirmed = features.locationShareCandidate();
    if (confirmed == null || !intent.sourceAssetId().equals(confirmed.sourceAssetId())
        || intent.latitude() != confirmed.latitude() || intent.longitude() != confirmed.longitude())
      throw new DiaryLocationShareConflictException();
  }

  void clear(Long diaryId) {
    shares.replace(diaryId, List.of(), DiaryLocationShareNotice.VERSION, clock.instant());
  }

  // 호출자는 같은 쓰기 트랜잭션에서 가족 변경과 동일한 반려동물 잠금을 잡는다.
  void replace(Long memberId, Long petId, Long diaryId, String token) {
    if (token.isEmpty()) {
      clear(diaryId);
      return;
    }
    var now = clock.instant();
    var recipients = family.recipients(memberId, petId);
    UUID id;
    try {
      id = UUID.fromString(token);
    } catch (IllegalArgumentException e) {
      throw new DiaryLocationShareConflictException();
    }
    if (!feature.enabled() || recipients.isEmpty()
        || !previews.consume(memberId, petId, id, DiaryLocationShareNotice.roster(recipients),
            DiaryLocationShareNotice.VERSION, now))
      throw new DiaryLocationShareConflictException();
    shares.replace(diaryId, recipients.stream().map(Recipient::memberId).toList(),
        DiaryLocationShareNotice.VERSION, now);
  }
}
