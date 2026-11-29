package com.pawmento.media.domain;

import com.pawmento.media.domain.exception.InvalidMediaStateException;

/** 일반 파일 메타데이터/응답과 분리한 비공개 EXIF 후보. */
public record MediaLocationCandidate(double latitude, double longitude, long consentRevision) {
  public MediaLocationCandidate {
    if (!Double.isFinite(latitude)
        || !Double.isFinite(longitude)
        || latitude < -90
        || latitude > 90
        || longitude < -180
        || longitude > 180
        || consentRevision <= 0) throw new InvalidMediaStateException();
  }

  @Override
  public String toString() {
    return "MediaLocationCandidate[REDACTED]";
  }
}
