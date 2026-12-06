package com.pawmento.member.application.port.in;

// consented: 지금 버전의 위치정보 이용약관에 동의했는지. currentVersion: 지금 위치정보 이용약관 버전
// revision: 위치 동의 세대. 위치를 쓰는 쪽이 기억해 두었다가 저장 직전에 같은지 확인한다 (#774)
public record GetLocationConsentResult(boolean consented, int currentVersion, long revision) {
}
