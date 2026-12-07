package com.pawmento.media.application.port.out;

// consented: 지금 버전의 위치정보 이용약관에 동의했는지. termsVersion: 지금 약관 버전
// revision: 위치 동의 세대. 업로드를 만드는 트랜잭션에서 같은지 다시 본다 (#776)
public record UploaderLocationConsent(boolean consented, int termsVersion, long revision) {}
