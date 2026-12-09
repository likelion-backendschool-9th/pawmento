package com.pawmento.diary.application.port.out;

// 다이어리 위치를 새로 쓰거나 네이버에 보내기 전에 회원의 위치정보 동의를 확인한다. 동의 확인 스위치가 꺼져 있으면 통과한다.
// 동의하지 않았으면 member가 던지는 예외가 그대로 올라간다(403 LOCATION_CONSENT_REQUIRED) (#678-S2·S3)
public interface RequireDiaryLocationConsentPort {

  // 동의 확인 스위치(pawmento.location.consent-gate.enabled)가 켜져 있는지. 산책과 같은 값이다
  boolean enabled();

  // 회원의 지금 위치 동의 세대. 회원 위치 게이트 안에서 처음 한 번 읽고, 쓰기·외부 전송 직전에 같은지 다시 본다 (#597 경합 1)
  long revision(Long memberId);

  // 처음 읽은 세대와 지금 세대가 다르면 409(LOCATION_CONSENT_CHANGED), 동의가 없으면 403이다.
  // 저장 트랜잭션 안에서 부르면 확인한 회원 행이 그 트랜잭션이 끝날 때까지 잠겨, 그 사이 철회가 저장보다 먼저 끝나지 않는다.
  // 반려동물 잠금보다 먼저 부른다(회원 → 반려동물 순서) (#597 경합 2·3, #776)
  void requireConsent(Long memberId, long expectedRevision);

  void requireCurrentAccountConsent(Long memberId, long expectedRevision);

  java.time.Instant lastRevokedAt(Long memberId);
}
