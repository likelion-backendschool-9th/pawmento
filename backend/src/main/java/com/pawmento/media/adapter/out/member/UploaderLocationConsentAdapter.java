package com.pawmento.media.adapter.out.member;

import com.pawmento.media.application.port.out.LoadUploaderLocationConsentPort;
import com.pawmento.media.application.port.out.UploaderLocationConsent;
import com.pawmento.member.application.port.in.GetLocationConsentQuery;
import com.pawmento.member.application.port.in.GetLocationConsentUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 회원의 위치정보 동의를 member의 조회 포트로 읽는다. 막지 않는 조회라 동의 확인 스위치와 관계없이 지금 값을 쓴다 (#678-R1)
@Component
@RequiredArgsConstructor
class UploaderLocationConsentAdapter implements LoadUploaderLocationConsentPort {
  private final GetLocationConsentUseCase getLocationConsentUseCase;

  @Override
  public UploaderLocationConsent load(Long memberId) {
    var result = getLocationConsentUseCase.get(new GetLocationConsentQuery(memberId));
    return new UploaderLocationConsent(
        result.consented(), result.currentVersion(), result.revision());
  }
}
