package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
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

  boolean needsDisclosure(EditDiaryEntryCommand c) {
    if (c.features().location().kind() == DiaryLocationChange.Kind.AUTO) return true;
    if (c.features().location().kind() != DiaryLocationChange.Kind.KEEP) return false;
    access.requireAccess(c.memberId(), c.petId());
    var e = DiaryEntryAccess.load(load, c.petId(), c.diaryId());
    e.requireAuthor(c.memberId());
    DiaryEntryAccess.version(e, c.version());
    return e.getLocationIntent() != null
        && e.getLocationIntent().mode() == com.pawmento.diary.domain.DiaryLocationIntent.Mode.AUTO;
  }

  DiaryWriteFeatures create(CreateDiaryEntryCommand c) {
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
    return resolve(
        c.memberId(),
        c.petId(),
        java.util.List.of(),
        c.features().attachmentIds() == null ? java.util.List.of() : c.features().attachmentIds(),
        null,
        c.features());
  }

  DiaryWriteFeatures edit(EditDiaryEntryCommand c) {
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
    return resolve(
        c.memberId(),
        c.petId(),
        attachments.find(entry.getId()),
        ids,
        entry.getLocationIntent(),
        c.features());
  }

  private DiaryWriteFeatures resolve(
      Long member,
      Long pet,
      java.util.List<Long> previous,
      java.util.List<Long> ids,
      com.pawmento.diary.domain.DiaryLocationIntent original,
      DiaryWriteFeatures f) {
    if (f.location().kind() == DiaryLocationChange.Kind.AUTO
        || (f.location().kind() == DiaryLocationChange.Kind.KEEP
            && original != null
            && original.mode() == com.pawmento.diary.domain.DiaryLocationIntent.Mode.AUTO)) {
      var snapshots = media.locations(member, pet, previous, ids);
      var value =
          DiaryAutomaticLocations.select(
              snapshots, original, f.location().kind() == DiaryLocationChange.Kind.AUTO);
      if (value.hasCoordinates() && value.placeName() == null && !value.equals(original))
        value =
            com.pawmento.diary.domain.DiaryLocationIntent.automatic(
                value.latitude(),
                value.longitude(),
                address(value.latitude(), value.longitude()),
                value.sourceAssetId(),
                value.consentRevision());
      return new DiaryWriteFeatures(
          f.attachmentIds(), new DiaryLocationChange(f.location().kind(), value), snapshots);
    }
    var change = f.location();
    if (change.kind() != DiaryLocationChange.Kind.MANUAL || change.intent().placeName() != null)
      return f;
    var v = change.intent();
    var name = map.resolveAddress(v.latitude(), v.longitude()).orElse(null);
    return new DiaryWriteFeatures(
        f.attachmentIds(), DiaryLocationChange.manual(v.latitude(), v.longitude(), name));
  }

  private String address(double latitude, double longitude) {
    gate.requireHealthy();
    var value = map.resolveAddress(latitude, longitude).orElse(null);
    gate.requireHealthy();
    return value;
  }
}
