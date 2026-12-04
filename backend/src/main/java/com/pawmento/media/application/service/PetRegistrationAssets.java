package com.pawmento.media.application.service;

import com.pawmento.media.application.exception.MediaAssetNotFoundException;
import com.pawmento.media.application.port.out.LockMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;

final class PetRegistrationAssets {
  private PetRegistrationAssets() {}

  static MediaAsset lockOwned(LockMediaAssetPort assets, Long memberId, Long assetId) {
    var asset = assets.findForUpdate(assetId).orElseThrow(MediaAssetNotFoundException::new);
    if (!asset.isRegistrationUpload() || !asset.getUploaderMemberId().equals(memberId)) {
      throw new MediaAssetNotFoundException();
    }
    return asset;
  }
}
