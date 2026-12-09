package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import com.pawmento.diary.domain.DiaryEntry;
import com.pawmento.diary.domain.DiaryLocationIntent;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CreateDiaryEntryTransaction {
  private final CheckDiaryPetAccessPort access;
  private final LoadDiaryAuthorNamePort authors;
  private final DiaryAttachmentsPort attachments;
  private final DiaryMediaPort media;
  private final DiaryResults results;
  private final DiaryLocationSharing sharing;
  private final SaveDiaryEntryPort save;
  private final java.time.Clock clock;
  private final DiaryLocationManager location;
  private final RecordDiaryLocationUsagePort usage;
  private final DiaryLocationWriteAuthorization authorization;

  @Transactional
  // revision: 회원 위치 게이트 안에서 처음 읽은 동의 세대. 위치를 쓰지 않는 저장이면 null이다
  public GetDiaryEntryResult create(CreateDiaryEntryCommand c, Long revision) {
    DiaryWritePolicy.requireSupported(c.features());
    // 위치를 쓰는 저장은 반려동물 잠금 전에 회원 동의와 세대를 확인하고 회원 행을 잡는다 (#678-S3, #776)
    int consentVersion = DiaryWritePolicy.writesLocation(c.features(), null)
        ? authorization.require(c.memberId(), c.petId(), DiaryWritePolicy.requireRevision(revision),
            c.features().locationWriteProof())
        : 0;
    boolean accountBased = consentVersion > 0 || authorization.accountBased();
    access.requireLockedWriteAccess(c.memberId(), c.petId());
    var ids =
        c.features().attachmentIds() == null
            ? java.util.List.<Long>of()
            : c.features().attachmentIds();
    media.lock(c.memberId(), c.petId(), java.util.List.of(), ids);
    if (c.features().expectedLocations() != null
        && !c.features()
            .expectedLocations()
            .equals(media.locations(c.memberId(), c.petId(), java.util.List.of(), ids)))
      throw new com.pawmento.diary.application.exception.DiaryVersionConflictException();
    var original =
        DiaryEntry.create(
            c.petId(),
            c.memberId(),
            c.content(),
            c.recordedDate(),
            clock.instant(),
            !ids.isEmpty(),
            authors.loadName(c.memberId()),
            c.title());
    if (c.features().location().intent() != null)
      original.changeLocation(c.memberId(), c.features().location().intent(), clock.instant());
    if (!accountBased) sharing.requireConfirmedLocation(c.features(), original.getLocationIntent());
    var entry = save.save(original);
    attachments.replace(entry.getId(), ids);
    media.change(c.memberId(), c.petId(), java.util.List.of(), ids);
    location.created(entry);
    // 위치를 붙여 저장했으면 같은 트랜잭션에서 확인자료를 남긴다. 사진 위치(AUTO)와 고른 위치(MANUAL)를 나눈다 (#510-S3)
    var intent = entry.getLocationIntent();
    if (intent != null && intent.hasCoordinates())
      usage.recordDiaryLocation(c.memberId(), intent.mode() == DiaryLocationIntent.Mode.AUTO);
    if (consentVersion > 0) authorization.store(entry.getId(), intent, consentVersion, revision);
    String shareToken = c.features().locationShareToken();
    if (!accountBased && shareToken != null)
      sharing.replace(c.memberId(), c.petId(), entry.getId(), shareToken);
    return results.one(entry);
  }
}
