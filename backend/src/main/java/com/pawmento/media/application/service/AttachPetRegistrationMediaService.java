package com.pawmento.media.application.service;

import com.pawmento.media.application.port.in.AttachPetRegistrationMediaCommand;
import com.pawmento.media.application.port.in.AttachPetRegistrationMediaUseCase;
import com.pawmento.media.application.port.out.LockMediaAssetPort;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class AttachPetRegistrationMediaService implements AttachPetRegistrationMediaUseCase {
  private final LockMediaAssetPort assets;
  private final SaveMediaAssetPort save;
  private final Clock clock;

  @Override
  public void attach(AttachPetRegistrationMediaCommand command) {
    var asset = PetRegistrationAssets.lockOwned(assets, command.memberId(), command.assetId());
    asset.attachToNewPet(command.petId(), clock.instant());
    save.save(asset);
  }
}
