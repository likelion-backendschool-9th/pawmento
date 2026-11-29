package com.pawmento.media.adapter.out.persistence;

import com.pawmento.media.domain.MediaLocationConsent;
import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/** 일반 업로드 응답에 노출하지 않는 자산별 사전 동의 기록. */
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MediaLocationConsentColumns {
  @Column(nullable = false, columnDefinition = "boolean default false")
  private boolean locationConsentGranted;

  @Column(length = 100)
  private String locationConsentPolicyVersion;

  private Instant locationConsentGrantedAt;
  private Instant locationConsentRevokedAt;

  @Column(nullable = false, columnDefinition = "bigint default 0")
  private long locationConsentRevision;

  static MediaLocationConsentColumns from(MediaLocationConsent consent) {
    var row = new MediaLocationConsentColumns();
    row.locationConsentGranted = consent.granted();
    row.locationConsentPolicyVersion = consent.policyVersion();
    row.locationConsentGrantedAt = consent.grantedAt();
    row.locationConsentRevokedAt = consent.revokedAt();
    row.locationConsentRevision = consent.revision();
    return row;
  }

  MediaLocationConsent toDomain() {
    return new MediaLocationConsent(
        locationConsentGranted,
        locationConsentPolicyVersion,
        locationConsentGrantedAt,
        locationConsentRevokedAt,
        locationConsentRevision);
  }
}
