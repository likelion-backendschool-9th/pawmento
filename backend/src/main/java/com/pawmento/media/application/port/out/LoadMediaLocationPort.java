package com.pawmento.media.application.port.out;

import com.pawmento.media.domain.MediaLocationCandidate;
import java.util.Optional;

public interface LoadMediaLocationPort {
  Optional<MediaLocationCandidate> findLocation(Long assetId);
}
