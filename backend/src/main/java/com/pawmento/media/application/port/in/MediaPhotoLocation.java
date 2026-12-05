package com.pawmento.media.application.port.in;

public record MediaPhotoLocation(
    Long assetId,
    boolean consentedImage,
    long revision,
    Double latitude,
    Double longitude,
    String placeName) {
  @Override
  public String toString() {
    return "MediaPhotoLocation[REDACTED]";
  }
}
