package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.DiaryLocationSharePreview;
import com.pawmento.diary.application.port.in.IssueDiaryLocationSharePreviewCommand;
import com.pawmento.diary.application.port.in.IssueDiaryLocationSharePreviewUseCase;
import com.pawmento.diary.application.port.out.CheckDiaryFamilyLocationSharingPort;
import com.pawmento.diary.application.port.out.CheckDiaryPetAccessPort;
import com.pawmento.diary.application.port.out.LoadDiaryLocationShareRecipientsPort;
import com.pawmento.diary.application.port.out.SaveDiaryLocationSharePreviewPort;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class IssueDiaryLocationSharePreviewService implements IssueDiaryLocationSharePreviewUseCase {
  private final CheckDiaryPetAccessPort access;
  private final CheckDiaryFamilyLocationSharingPort feature;
  private final LoadDiaryLocationShareRecipientsPort family;
  private final SaveDiaryLocationSharePreviewPort previews;
  private final Clock clock;

  @Override
  @Transactional
  public DiaryLocationSharePreview issue(IssueDiaryLocationSharePreviewCommand command) {
    access.requireLockedWriteAccess(command.memberId(), command.petId());
    if (!feature.enabled()) return new DiaryLocationSharePreview(null, List.of());
    var recipients = family.recipients(command.memberId(), command.petId());
    if (recipients.isEmpty()) return new DiaryLocationSharePreview(null, List.of());
    var token = UUID.randomUUID();
    previews.issue(
        command.memberId(), command.petId(), token, DiaryLocationShareNotice.roster(recipients),
        DiaryLocationShareNotice.VERSION, clock.instant().plus(Duration.ofMinutes(15)));
    return new DiaryLocationSharePreview(token.toString(), recipients);
  }
}
