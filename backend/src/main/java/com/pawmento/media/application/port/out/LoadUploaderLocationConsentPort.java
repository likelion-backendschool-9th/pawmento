package com.pawmento.media.application.port.out;

// 업로드 세션을 만들 때 올리는 회원의 위치정보 이용약관 동의를 읽는다. 잠그지 않고 동의가 없어도 막지 않는다 (#678-R1)
public interface LoadUploaderLocationConsentPort {
  UploaderLocationConsent load(Long memberId);
}
