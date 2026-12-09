package com.pawmento.diary.adapter.out.member;

import com.pawmento.diary.application.port.out.RequireDiaryLocationConsentPort;
import com.pawmento.member.application.port.in.CheckLocationConsentUseCase;
import com.pawmento.member.application.port.in.GetLocationConsentQuery;
import com.pawmento.member.application.port.in.GetLocationConsentUseCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 다이어리 위치의 동의 확인을 member 도메인에 맡긴다. member의 입력 포트만 부른다. 스위치는 산책(map의 LocationConsentAdapter)과
 * 같은 pawmento.location.consent-gate.enabled다(#678 작업 순서 6, #730). 꺼져 있으면 회원 행도 잠그지 않는다
 */
@Component
class DiaryLocationConsentAdapter implements RequireDiaryLocationConsentPort {
  private final CheckLocationConsentUseCase checkLocationConsentUseCase;

  private final GetLocationConsentUseCase getLocationConsentUseCase;

  private final boolean enabled;

  DiaryLocationConsentAdapter(
      CheckLocationConsentUseCase checkLocationConsentUseCase,
      GetLocationConsentUseCase getLocationConsentUseCase,
      @Value("${pawmento.location.consent-gate.enabled:false}") boolean enabled) {
    this.checkLocationConsentUseCase = checkLocationConsentUseCase;
    this.getLocationConsentUseCase = getLocationConsentUseCase;
    this.enabled = enabled;
  }

  @Override
  public boolean enabled() {
    return enabled;
  }

  @Override
  public long revision(Long memberId) {
    return getLocationConsentUseCase.get(new GetLocationConsentQuery(memberId)).revision();
  }

  @Override
  public void requireConsent(Long memberId, long expectedRevision) {
    if (enabled()) requireCurrentAccountConsent(memberId, expectedRevision);
  }

  @Override
  public java.time.Instant lastRevokedAt(Long memberId) {
    return getLocationConsentUseCase.get(new GetLocationConsentQuery(memberId)).lastRevokedAt();
  }

  @Override
  public void requireCurrentAccountConsent(Long memberId, long expectedRevision) {
    checkLocationConsentUseCase.requireConsent(memberId, expectedRevision);
  }
}
