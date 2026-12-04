package com.pawmento.media.application.service;

import com.pawmento.media.application.exception.MediaAssetNotFoundException;
import com.pawmento.media.application.port.in.PetRegistrationMediaUseCase;
import com.pawmento.media.application.port.out.LockMediaAssetPort;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PetRegistrationMediaService implements PetRegistrationMediaUseCase {
  private final LockMediaAssetPort load;
  private final SaveMediaAssetPort save;
  private final Clock clock;

  @Override
  public Long lockForRegistration(Long memberId, Long assetId) {
    MediaAsset asset = lockOwnedRegistrationAsset(memberId, assetId);
    if (asset.getPetId() == null) asset.requireAvailableForPetRegistration(clock.instant());
    return asset.getPetId();
  }

  @Override
  public void attachToNewPet(Long memberId, Long assetId, Long petId) {
    MediaAsset asset = lockOwnedRegistrationAsset(memberId, assetId);
    asset.attachToNewPet(petId, clock.instant());
    save.save(asset);
  }

  private MediaAsset lockOwnedRegistrationAsset(Long memberId, Long assetId) {
    var asset = load.findForUpdate(assetId).orElseThrow(MediaAssetNotFoundException::new);
    if (!asset.isRegistrationUpload() || !asset.getUploaderMemberId().equals(memberId))
      throw new MediaAssetNotFoundException();
    return asset;
  }
}
