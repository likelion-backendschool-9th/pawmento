package com.pawmento.media.domain;

import java.util.Objects;
import java.util.Optional;

public record MediaValidationResult(
    VerifiedMedia media, Optional<MediaLocationCandidate> location) {
  public MediaValidationResult {
    Objects.requireNonNull(media);
    Objects.requireNonNull(location);
  }
}
