package com.pawmento.member.application.port.out;

// 아직 쓸 수 있는 복구 토큰이 가리키는 회원과, 발급할 때의 탈퇴 세대 (#155-R4)
public record RestoreTicket(Long tokenId, Long memberId, int authVersion) {
}
