package com.pawmento.diary.adapter.out.member;

import com.pawmento.diary.application.port.out.RequireDiaryLocationConsentPort;
import com.pawmento.member.application.port.in.CheckLocationConsentUseCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 다이어리 위치의 동의 확인을 member 도메인에 맡긴다. member의 입력 포트만 부른다. 스위치는 산책(map의 LocationConsentAdapter)과
 * 같은 pawmento.location.consent-gate.enabled다(#678 작업 순서 6, #730). 꺼져 있으면 회원 행도 잠그지 않는다
 */
@Component
class DiaryLocationConsentAdapter implements RequireDiaryLocationConsentPort {
  private final CheckLocationConsentUseCase checkLocationConsentUseCase;

  private final boolean enabled;

  DiaryLocationConsentAdapter(
      CheckLocationConsentUseCase checkLocationConsentUseCase,
      @Value("${pawmento.location.consent-gate.enabled:false}") boolean enabled) {
    this.checkLocationConsentUseCase = checkLocationConsentUseCase;
    this.enabled = enabled;
  }

  @Override
  public boolean enabled() {
    return enabled;
  }

  @Override
  public void requireConsent(Long memberId) {
    if (enabled()) checkLocationConsentUseCase.requireConsent(memberId);
  }
}
