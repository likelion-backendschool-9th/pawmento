package com.pawmento.media.application.port.out;

// consented: 지금 버전의 위치정보 이용약관에 동의했는지. termsVersion: 지금 약관 버전
public record UploaderLocationConsent(boolean consented, int termsVersion) {}
