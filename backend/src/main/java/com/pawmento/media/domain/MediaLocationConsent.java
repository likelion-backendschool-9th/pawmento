package com.pawmento.media.domain;

import com.pawmento.media.domain.exception.InvalidMediaException;
import com.pawmento.media.domain.exception.InvalidMediaStateException;
import java.time.Instant;

/** 사진 한 자산의 동의 기록. 회원은 자산의 uploaderMemberId이며 다른 자산에 승계하지 않는다. */
public record MediaLocationConsent(
    boolean granted, String policyVersion, Instant grantedAt, Instant revokedAt, long revision) {
  public static final String POLICY_VERSION = "diary-photo-location-v1";

  public MediaLocationConsent {
    if (revision < 0
        || (revision == 0
            && (granted || policyVersion != null || grantedAt != null || revokedAt != null))
        || (revision > 0
            && (policyVersion == null
                || policyVersion.isBlank()
                || policyVersion.length() > 100
                || grantedAt == null
                || (granted && revokedAt != null)
                || (!granted && (revokedAt == null || revokedAt.isBefore(grantedAt))))))
      throw new InvalidMediaStateException();
  }

  public static MediaLocationConsent none() {
    return new MediaLocationConsent(false, null, null, null, 0);
  }

  public static void requireSupportedPolicy(String version) {
    if (!POLICY_VERSION.equals(version))
      throw new InvalidMediaException(InvalidMediaException.Reason.INVALID_LOCATION_POLICY);
  }

  public static MediaLocationConsent grant(String version, Instant now) {
    requireSupportedPolicy(version);
    return new MediaLocationConsent(true, version, now, null, 1);
  }

  public MediaLocationConsent revoke(Instant now) {
    if (!granted) return this;
    return new MediaLocationConsent(
        false, policyVersion, grantedAt, now, Math.addExact(revision, 1));
  }
}
