package com.pawmento.member.application.port.in;

// 복구 쿠키의 토큰 원문. 쿠키가 없으면 null
public record RestoreMemberCommand(String restoreToken) {
}
