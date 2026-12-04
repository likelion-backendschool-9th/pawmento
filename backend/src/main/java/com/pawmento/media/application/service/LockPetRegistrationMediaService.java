package com.pawmento.media.application.service;

import com.pawmento.media.application.port.in.LockPetRegistrationMediaCommand;
import com.pawmento.media.application.port.in.LockPetRegistrationMediaResult;
import com.pawmento.media.application.port.in.LockPetRegistrationMediaUseCase;
import com.pawmento.media.application.port.out.LockMediaAssetPort;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class LockPetRegistrationMediaService implements LockPetRegistrationMediaUseCase {
  private final LockMediaAssetPort assets;
  private final Clock clock;

  @Override
  public LockPetRegistrationMediaResult lock(LockPetRegistrationMediaCommand command) {
    var asset = PetRegistrationAssets.lockOwned(assets, command.memberId(), command.assetId());
    if (asset.getPetId() == null) {
      asset.requireAvailableForPetRegistration(clock.instant());
    }
    return new LockPetRegistrationMediaResult(asset.getPetId());
  }
}
