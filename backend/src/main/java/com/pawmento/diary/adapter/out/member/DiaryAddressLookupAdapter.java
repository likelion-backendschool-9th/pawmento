package com.pawmento.diary.adapter.out.member;

import com.pawmento.diary.application.port.out.CheckDiaryAddressLookupPort;
import com.pawmento.member.application.port.in.GetLocationConsentQuery;
import com.pawmento.member.application.port.in.GetLocationConsentUseCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 후보 주소 조회 스위치와 회원 동의를 확인한다. 스위치는 고친 약관이 공개되고 그 버전의 동의와 #510 확인자료 기록이 준비된 배포에서만
 * 켠다(#678 작업 순서 5). 동의는 member의 조회 포트로 읽고 동의 확인 스위치와 관계없이 지금 값을 쓴다
 */
@Component
class DiaryAddressLookupAdapter implements CheckDiaryAddressLookupPort {
  private final GetLocationConsentUseCase getLocationConsentUseCase;

  private final boolean enabled;

  DiaryAddressLookupAdapter(
      GetLocationConsentUseCase getLocationConsentUseCase,
      @Value("${pawmento.diary.candidate-address.enabled:false}") boolean enabled) {
    this.getLocationConsentUseCase = getLocationConsentUseCase;
    this.enabled = enabled;
  }

  @Override
  public boolean enabled() {
    return enabled;
  }

  @Override
  public boolean consented(Long memberId) {
    return getLocationConsentUseCase.get(new GetLocationConsentQuery(memberId)).consented();
  }
}
