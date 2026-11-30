package com.pawmento.media.application.service;

import com.pawmento.media.application.exception.MediaAssetNotFoundException;
import com.pawmento.media.application.port.in.*;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class ChangeMediaLocationConsentService implements ChangeMediaLocationConsentUseCase {
  private final LoadMediaAssetPort read;
  private final LockMediaAssetPort locks;
  private final SaveMediaAssetPort save;
  private final StoreMediaLocationPort locations;
  private final MediaWorkQueuePort jobs;
  private final CancelMediaUploadPort cancel;
  private final java.time.Clock clock;

  @Transactional(readOnly = true)
  public void requireOwner(ChangeMediaLocationConsentCommand c) {
    var a = read.findById(c.assetId()).orElseThrow(MediaAssetNotFoundException::new);
    a.requireDiaryOwner(c.memberId(), c.petId());
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public boolean revoke(ChangeMediaLocationConsentCommand c) {
    var a = locks.findForUpdate(c.assetId()).orElseThrow(MediaAssetNotFoundException::new);
    a.requireDiaryOwner(c.memberId(), c.petId());
    if (!a.revokeLocationConsent(clock.instant())) return false;
    locations.replace(a.getId(), Optional.empty());
    save.save(a);
    if (a.getStatus() == MediaUploadStatus.DELETING)
      jobs.enqueueDeletion(a.getId(), clock.instant());
    return true;
  }

  @Transactional(readOnly = true)
  public void cancelAfterCommit(ChangeMediaLocationConsentCommand c) {
    var a = read.findById(c.assetId()).orElseThrow(MediaAssetNotFoundException::new);
    a.requireDiaryOwner(c.memberId(), c.petId());
    if (a.getLocationConsent().revokedAt() != null) cancel.cancel(a.getTemporaryStorageKey());
  }
}
