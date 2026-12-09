package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import com.pawmento.diary.application.port.out.LoadDiaryFamilyLocationReadPolicyPort.Policy;
import com.pawmento.diary.domain.DiaryEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DiaryLocationPreparation {
  private final CheckDiaryPetAccessPort access;
  private final LoadDiaryEntryPort load;
  private final DiaryAttachmentsPort attachments;
  private final DiaryMapPort map;
  private final java.time.Clock clock;
  private final DiaryMediaPort media;
  private final LocationDisclosureGatePort gate;
  private final RecordDiaryLocationUsagePort usage;
  private final RequireDiaryLocationConsentPort consent;
  private final DiaryLocationWriteAuthorization authorization;

  boolean needsDisclosure(EditDiaryEntryCommand c) {
    if (c.features().location().kind() == DiaryLocationChange.Kind.AUTO) return true;
    if (c.features().location().kind() != DiaryLocationChange.Kind.KEEP) return false;
    access.requireAccess(c.memberId(), c.petId());
    var e = DiaryEntryAccess.load(load, c.petId(), c.diaryId());
    e.requireAuthor(c.memberId());
    DiaryEntryAccess.version(e, c.version());
    return DiaryWritePolicy.keepsSavedAuto(c.features().location().kind(), e.getLocationIntent());
  }

  // revision: 회원 위치 게이트 안에서 처음 읽은 동의 세대. 위치를 쓰지 않는 저장이면 null이고 네이버에 보내지 않는다
  DiaryWriteFeatures create(CreateDiaryEntryCommand c, Long revision) {
    access.requireAccess(c.memberId(), c.petId());
    DiaryEntry.validateDraft(
        c.petId(),
        c.memberId(),
        c.content(),
        c.recordedDate(),
        clock.instant(),
        c.features().attachmentIds() != null && !c.features().attachmentIds().isEmpty());
    media.validate(
        c.memberId(),
        c.petId(),
        java.util.List.of(),
        c.features().attachmentIds() == null ? java.util.List.of() : c.features().attachmentIds());
    var policy = authorization.currentPolicy();
    verifyNewLocation(policy, c.memberId(), c.petId(), c.features(), null, revision);
    return resolve(
        c.memberId(),
        c.petId(),
        java.util.List.of(),
        c.features().attachmentIds() == null ? java.util.List.of() : c.features().attachmentIds(),
        null,
        c.features(),
        revision,
        policy.accountBased());
  }

  DiaryWriteFeatures edit(EditDiaryEntryCommand c, Long revision) {
    access.requireAccess(c.memberId(), c.petId());
    var entry = DiaryEntryAccess.load(load, c.petId(), c.diaryId());
    entry.requireAuthor(c.memberId());
    DiaryEntryAccess.version(entry, c.version());
    var ids =
        c.features().attachmentIds() == null
            ? attachments.find(entry.getId())
            : c.features().attachmentIds();
    if (c.titleChange().provided())
      entry.changeTitle(c.memberId(), c.titleChange().title(), clock.instant());
    entry.edit(c.memberId(), c.content(), c.recordedDate(), clock.instant(), !ids.isEmpty());
    media.validate(c.memberId(), c.petId(), attachments.find(entry.getId()), ids);
    var policy = authorization.currentPolicy();
    verifyNewLocation(policy, c.memberId(), c.petId(), c.features(), entry.getLocationIntent(), revision);
    if (policy.accountBased() && c.features().attachmentIds() == null
        && c.features().location().kind() == DiaryLocationChange.Kind.KEEP) return c.features();
    return resolve(
        c.memberId(),
        c.petId(),
        attachments.find(entry.getId()),
        ids,
        entry.getLocationIntent(),
        c.features(),
        revision,
        policy.accountBased());
  }

  private void verifyNewLocation(Policy policy, Long member, Long pet, DiaryWriteFeatures features,
      com.pawmento.diary.domain.DiaryLocationIntent previous, Long revision) {
    if (policy.accountBased() && DiaryWritePolicy.writesLocation(features, previous))
      authorization.require(policy, member, pet, DiaryWritePolicy.requireRevision(revision), features.locationWriteProof());
  }

  private DiaryWriteFeatures resolve(
      Long member,
      Long pet,
      java.util.List<Long> previous,
      java.util.List<Long> ids,
      com.pawmento.diary.domain.DiaryLocationIntent original,
      DiaryWriteFeatures f,
      Long revision,
      boolean accountBased) {
    if (f.location().kind() == DiaryLocationChange.Kind.AUTO
        || DiaryWritePolicy.keepsSavedAuto(f.location().kind(), original)) {
      var snapshots = media.locations(member, pet, previous, ids);
      var usable = snapshots;
      if (accountBased) {
        var revokedAt = consent.lastRevokedAt(member);
        if (revokedAt != null)
          usable = snapshots.stream()
              .filter(photo -> photo.consentGrantedAt() != null && photo.consentGrantedAt().isAfter(revokedAt))
              .toList();
      }
      var value = DiaryAutomaticLocations.select(
          usable, original, f.location().kind() == DiaryLocationChange.Kind.AUTO);
      if (value.hasCoordinates() && value.placeName() == null && !value.equals(original))
        value =
            com.pawmento.diary.domain.DiaryLocationIntent.automatic(
                value.latitude(),
                value.longitude(),
                address(member, revision, value.latitude(), value.longitude()),
                value.sourceAssetId(),
                value.consentRevision());
      return new DiaryWriteFeatures(
          f.attachmentIds(), new DiaryLocationChange(f.location().kind(), value), snapshots,
          f.locationShareToken(), f.locationShareCandidate(), f.locationWriteProof());
    }
    var change = f.location();
    if (change.kind() != DiaryLocationChange.Kind.MANUAL || change.intent().placeName() != null)
      return f;
    var v = change.intent();
    var name = lookup(member, revision, false, v.latitude(), v.longitude());
    return new DiaryWriteFeatures(
        f.attachmentIds(), DiaryLocationChange.manual(v.latitude(), v.longitude(), name),
        null, f.locationShareToken(), f.locationShareCandidate(), f.locationWriteProof());
  }

  private String address(Long member, Long revision, double latitude, double longitude) {
    gate.requireHealthy();
    var value = lookup(member, revision, true, latitude, longitude);
    gate.requireHealthy();
    return value;
  }

  // 네이버에 좌표를 보내기 전에 확인자료를 남긴다. 사진 위치와 고른 위치가 같은 순서를 지킨다 (#510-S4)
  // 미동의 회원의 좌표는 네이버에 보내지 않는다. 동의 확인 스위치가 꺼져 있으면 지금처럼 보낸다 (#678-S3, #732 리뷰)
  // 회원 위치 게이트 안에서 처음 읽은 세대가 그대로인지 보내기 직전에 다시 본다. 철회가 먼저 수락됐으면 요청 0회다 (#597 경합 7, #776)
  private String lookup(Long member, Long revision, boolean photo, double latitude, double longitude) {
    if (revision == null)
      throw new IllegalStateException("위치를 네이버에 보내려면 회원 위치 게이트 안에서 읽은 동의 세대가 필요합니다.");
    consent.requireConsent(member, revision);
    usage.recordAddressLookup(member, photo);
    return map.resolveAddress(latitude, longitude).orElse(null);
  }
}
