package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import com.pawmento.diary.domain.DiaryLocationIntent;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EditDiaryEntryTransaction {
  private final CheckDiaryPetAccessPort access;
  private final DiaryAttachmentsPort attachments;
  private final DiaryMediaPort media;
  private final DiaryResults results;
  private final DiaryLocationSharing sharing;
  private final LoadDiaryEntryPort load;
  private final SaveDiaryEntryPort save;
  private final java.time.Clock clock;
  private final DiaryLocationManager location;
  private final RecordDiaryLocationUsagePort usage;
  private final DiaryLocationWriteAuthorization authorization;

  @Transactional
  // revision: 회원 위치 게이트 안에서 처음 읽은 동의 세대. 위치를 쓰지 않는 저장이면 null이다
  public GetDiaryEntryResult edit(EditDiaryEntryCommand c, Long revision) {
    DiaryWritePolicy.requireSupported(c.features());
    access.requireAccess(c.memberId(), c.petId());
    var entry = DiaryEntryAccess.load(load, c.petId(), c.diaryId());
    entry.requireAuthor(c.memberId());
    DiaryEntryAccess.version(entry, c.version());
    // 위치를 쓰는 저장(저장된 AUTO의 첨부 변경 포함)은 반려동물 잠금 전에 회원 동의와 세대를 확인하고 회원 행을 잡는다 (#678-S3, #776)
    boolean writesLocation = DiaryWritePolicy.writesLocation(c.features(), entry.getLocationIntent());
    int consentVersion = writesLocation
        ? authorization.require(c.memberId(), c.petId(), DiaryWritePolicy.requireRevision(revision),
            c.features().locationWriteProof())
        : 0;
    boolean accountBased = consentVersion > 0 || authorization.accountBased();
    access.requireLockedWriteAccess(c.memberId(), c.petId());
    entry = DiaryEntryAccess.locked(load, c.petId(), c.diaryId());
    DiaryEntryAccess.version(entry, c.version());
    DiaryLocationManager.next(entry.getVersion());
    var previousLocation = entry.getLocationIntent();
    var observed = location.observe(entry);
    boolean explicit = c.features().location().kind() != DiaryLocationChange.Kind.KEEP;
    if (!explicit) location.requireCoherent(entry, observed);
    if (c.content() == null
        && c.recordedDate() == null
        && c.features().attachmentIds() == null
        && !explicit
        && c.features().locationShareToken() == null
        && !c.titleChange().provided())
      throw new com.pawmento.diary.domain.exception.InvalidDiaryEntryException();
    // 조건부 부모 갱신이 경합에서 지면 첨부 변경도 진행하지 않는다.
    var previous = attachments.find(entry.getId());
    var next = c.features().attachmentIds() == null ? previous : c.features().attachmentIds();
    media.lock(c.memberId(), c.petId(), previous, next);
    if (c.features().expectedLocations() != null
        && !c.features()
            .expectedLocations()
            .equals(media.locations(c.memberId(), c.petId(), previous, next)))
      throw new com.pawmento.diary.application.exception.DiaryVersionConflictException();
    if (c.titleChange().provided())
      entry.changeTitle(c.memberId(), c.titleChange().title(), clock.instant());
    entry.edit(c.memberId(), c.content(), c.recordedDate(), clock.instant(), !next.isEmpty());
    if (explicit || c.features().expectedLocations() != null)
      entry.changeLocation(c.memberId(), c.features().location().intent(), clock.instant());
    if (!accountBased) sharing.requireConfirmedLocation(c.features(), entry.getLocationIntent());
    var saved = save.save(entry);
    attachments.replace(entry.getId(), next);
    media.change(c.memberId(), c.petId(), previous, next);
    location.synchronize(saved, observed, explicit);
    // 이번 요청이 위치를 바꿨고 좌표가 있으면 확인자료를 남긴다. 위치를 건드리지 않은 수정과 위치를 뗀 수정은 남기지 않는다 (#510-S3)
    var intent = saved.getLocationIntent();
    if ((explicit || c.features().expectedLocations() != null) && intent != null && intent.hasCoordinates())
      usage.recordDiaryLocation(c.memberId(), intent.mode() == DiaryLocationIntent.Mode.AUTO);
    if (writesLocation || explicit) authorization.store(saved.getId(), intent, consentVersion, revision);
    String shareToken = accountBased ? null : c.features().locationShareToken();
    if (shareToken != null)
      sharing.replace(c.memberId(), c.petId(), saved.getId(), shareToken);
    if (shareToken == null && !java.util.Objects.equals(previousLocation, intent))
      sharing.clear(saved.getId());
    return results.one(saved);
  }
}
