package com.pawmento.member.application.port.in;

import java.util.Set;

// 막힌 회원이 동의 화면에서 본 약관 묶음 버전과 동의한 항목 이름 (#506-S9)
public record AgreeConsentCommand(Long memberId, Integer version, Set<String> agreed) {
}
