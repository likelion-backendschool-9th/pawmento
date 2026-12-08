package com.pawmento.media.application.service;

import com.pawmento.media.application.port.out.CountMediaReferencesPort;
import com.pawmento.media.application.port.out.LockMediaAssetPort;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaPurpose;
import com.pawmento.media.domain.MediaUploadStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class MediaReferenceReconciliationTransaction {
  record Result(MediaPurpose purpose, int previousCount, long actualCount, boolean corrected) {}

  private final LockMediaAssetPort assets;
  private final CountMediaReferencesPort references;
  private final SaveMediaAssetPort save;

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public Result reconcile(Long id) {
    var asset = assets.findForUpdate(id).orElse(null);
    if (asset == null) return null;

    int previous = asset.getReferenceCount();
    long actual = references.count(id, asset.getPurpose());
    boolean unregisteredProfile = asset.getPurpose() == MediaPurpose.PET_PROFILE && asset.getPetId() == null;
    if (asset.getStatus() != MediaUploadStatus.READY || unregisteredProfile) {
      return actual == 0 ? null : new Result(asset.getPurpose(), previous, actual, false);
    }
    if (previous == actual) return null;

    asset.correctReferenceCount(Math.toIntExact(actual));
    save.save(asset);
    return new Result(asset.getPurpose(), previous, actual, true);
  }
}
