package com.pawmento.media.adapter.out.member;

import com.pawmento.media.application.port.out.RequireUploaderLocationConsentPort;
import com.pawmento.member.application.port.in.CheckLocationConsentUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 업로드 트랜잭션 안에서 member의 입력 포트로 동의 세대를 다시 확인한다. 동의를 기록하는 업로드에서만 부르므로
// 동의 확인 스위치와 관계없이 확인한다 (#776)
@Component
@RequiredArgsConstructor
class UploaderLocationConsentCheckAdapter implements RequireUploaderLocationConsentPort {
  private final CheckLocationConsentUseCase checkLocationConsentUseCase;

  @Override
  public void requireConsent(Long memberId, long expectedRevision) {
    checkLocationConsentUseCase.requireConsent(memberId, expectedRevision);
  }
}
