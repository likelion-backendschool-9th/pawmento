package com.pawmento.member.application.port.in;

// 복구 쿠키의 토큰 원문(쿠키가 없으면 null)과, 화면이 복구 안내(409)에서 받아 둔 공개 키.
// 키가 그 토큰의 것이 아니면(다른 탭에서 다른 계정의 복구 안내를 받아 쿠키가 바뀜) 복구하지 않는다 (#701-S7)
public record RestoreMemberCommand(String restoreToken, String restoreKey) {
}
