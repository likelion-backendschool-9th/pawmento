package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.DiaryPhotoLocation;
import com.pawmento.diary.domain.DiaryLocationIntent;
import java.util.*;

final class DiaryAutomaticLocations {
  private DiaryAutomaticLocations() {}

  static DiaryLocationIntent select(
      List<DiaryPhotoLocation> photos, DiaryLocationIntent previous, boolean explicit) {
    if (explicit && photos.stream().noneMatch(DiaryPhotoLocation::consentedImage))
      throw new com.pawmento.diary.application.exception.DiaryAutoLocationUnavailableException();
    var p =
        photos.stream()
            .filter(v -> v.consentedImage() && v.latitude() != null)
            .findFirst()
            .orElse(null);
    if (p == null) return DiaryLocationIntent.automatic(null, null, null, null, null);
    String name =
        previous != null
                && previous.mode() == DiaryLocationIntent.Mode.AUTO
                && Objects.equals(previous.sourceAssetId(), p.assetId())
                && Objects.equals(previous.consentRevision(), p.revision())
                && Objects.equals(previous.latitude(), p.latitude())
                && Objects.equals(previous.longitude(), p.longitude())
            ? previous.placeName()
            : null;
    return DiaryLocationIntent.automatic(
        p.latitude(), p.longitude(), name, p.assetId(), p.revision());
  }
}
