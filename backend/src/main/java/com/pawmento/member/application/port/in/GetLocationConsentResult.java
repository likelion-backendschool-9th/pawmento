package com.pawmento.member.application.port.in;

// consented: 지금 버전의 위치정보 이용약관에 동의했는지. currentVersion: 지금 위치정보 이용약관 버전
public record GetLocationConsentResult(boolean consented, int currentVersion) {
}
