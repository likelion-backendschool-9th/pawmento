package com.pawmento.media.application.port.in;

import java.time.Instant;

public record MediaPhotoLocation(
    Long assetId,
    boolean consentedImage,
    long revision,
    Double latitude,
    Double longitude,
    String placeName,
    Instant consentGrantedAt) {
  @Override
  public String toString() {
    return "MediaPhotoLocation[REDACTED]";
  }
}
