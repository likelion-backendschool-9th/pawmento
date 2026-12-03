package com.pawmento.member.application.port.in;

import java.util.Set;

// 가입 화면이 본 약관 묶음 버전과 동의한 항목 이름 (#506-R2). 이름을 항목으로 바꾸는 것은 서비스가 한다
public record SignUpConsent(Integer version, Set<String> agreed) {
}
