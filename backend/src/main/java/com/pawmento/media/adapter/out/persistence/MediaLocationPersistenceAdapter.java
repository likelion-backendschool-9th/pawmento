package com.pawmento.media.adapter.out.persistence;

import com.pawmento.media.application.exception.*;
import com.pawmento.media.application.port.out.StoreMediaLocationPort;
import com.pawmento.media.domain.MediaLocationCandidate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class MediaLocationPersistenceAdapter implements StoreMediaLocationPort {
  private final MediaAssetLocationJpaRepository locations;

  @Override
  public void replace(Long assetId, Optional<MediaLocationCandidate> candidate) {
    try {
      MediaPersistenceOperations.execute(
          () -> {
            if (candidate.isPresent())
              locations.saveAndFlush(
                  MediaAssetLocationJpaEntity.from(assetId, candidate.orElseThrow()));
            else locations.deleteById(assetId);
          });
    } catch (MediaPersistenceUnavailableException e) {
      throw new MediaLocationPersistenceUnavailableException(e);
    }
  }
}
