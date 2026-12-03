package com.pawmento.member.application.port.in;

// 위치 기능을 처음 쓸 때 화면이 본 위치정보 이용약관 버전 (#506-S14)
public record AgreeLocationConsentCommand(Long memberId, Integer version) {
}
