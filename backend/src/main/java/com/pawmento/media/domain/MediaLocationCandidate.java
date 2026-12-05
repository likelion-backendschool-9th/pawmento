package com.pawmento.media.domain;

import com.pawmento.media.domain.exception.InvalidMediaStateException;

/**
 * 일반 파일 메타데이터/응답과 분리한 비공개 EXIF 후보. placeName은 후보 조회 때 한 번 찾아 보관한 주소이고, 아직 찾지 않았거나
 * 찾지 못했으면 null이다 (#678-R3)
 */
public record MediaLocationCandidate(
    double latitude, double longitude, long consentRevision, String placeName) {
  public static final int MAX_PLACE_NAME_LENGTH = 255;

  public MediaLocationCandidate(double latitude, double longitude, long consentRevision) {
    this(latitude, longitude, consentRevision, null);
  }

  public MediaLocationCandidate {
    if (!Double.isFinite(latitude)
        || !Double.isFinite(longitude)
        || latitude < -90
        || latitude > 90
        || longitude < -180
        || longitude > 180
        || consentRevision <= 0
        || (placeName != null
            && (placeName.isBlank() || placeName.length() > MAX_PLACE_NAME_LENGTH)))
      throw new InvalidMediaStateException();
  }

  @Override
  public String toString() {
    return "MediaLocationCandidate[REDACTED]";
  }
}
