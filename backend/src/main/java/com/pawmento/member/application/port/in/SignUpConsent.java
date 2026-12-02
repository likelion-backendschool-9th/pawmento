package com.pawmento.member.application.port.in;

import java.util.Set;

import com.pawmento.member.domain.ConsentItem;

// 가입 화면이 본 약관 묶음 버전과 동의한 항목 (#506-R2)
public record SignUpConsent(Integer version, Set<ConsentItem> agreed) {
}
