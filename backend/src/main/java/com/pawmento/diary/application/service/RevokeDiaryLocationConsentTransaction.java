package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RevokeDiaryLocationConsentTransaction {
  private final CheckDiaryPetAccessPort access;
  private final DiaryMediaPort media;
  private final DiaryAttachmentsPort attachments;
  private final LoadDiaryEntryPort load;
  private final SaveDiaryEntryPort save;
  private final DiaryLocationManager locations;
  private final DiaryLocationSharing sharing;
  private final DiaryLocationWriteAuthorization authorization;
  private final java.time.Clock clock;

  @Transactional
  public boolean revoke(RevokeDiaryLocationConsentCommand c) {
    access.requireLockedWriteAccess(c.memberId(), c.petId());
    media.requireConsentOwner(c.memberId(), c.petId(), c.assetId());
    var entries =
        attachments.autoLinkedDiaryIds(c.petId(), c.assetId()).stream()
            .map(id -> DiaryEntryAccess.locked(load, c.petId(), id))
            .toList();
    var ids = new TreeSet<Long>();
    ids.add(c.assetId());
    for (var e : entries) ids.addAll(attachments.find(e.getId()));
    var all = List.copyOf(ids);
    media.lock(c.memberId(), c.petId(), all, all);
    if (!media.revokeConsent(c.memberId(), c.petId(), c.assetId())) return false;
    for (var e : entries) {
      var old = locations.observe(e);
      locations.requireCoherent(e, old);
      var linked = attachments.find(e.getId());
      var next =
          DiaryAutomaticLocations.select(
              media.locations(e.getCreatedBy(), c.petId(), linked, linked),
              e.getLocationIntent(),
              false);
      if (e.refreshAutomaticLocation(next, clock.instant())) {
        locations.synchronize(save.save(e), old, true);
        sharing.clear(e.getId());
        authorization.locationRecalculatedWithoutProof(e.getId(), next);
      }
    }
    return true;
  }
}
