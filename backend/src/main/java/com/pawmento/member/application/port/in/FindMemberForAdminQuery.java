package com.pawmento.member.application.port.in;

// 관리자 회원 기본 조회 (#665, #883). memberId 또는 (nickname, tag) 중 하나만 준다.
// 형식 검증은 관리자 컨트롤러가 먼저 하므로, 둘 다 주거나 둘 다 비우면 부르는 쪽 실수로 본다
public record FindMemberForAdminQuery(Long memberId, String nickname, String tag) {

	public FindMemberForAdminQuery {
		boolean byNickname = nickname != null || tag != null;
		if ((memberId != null) == byNickname || (byNickname && (nickname == null || tag == null))) {
			throw new IllegalArgumentException("회원 ID 또는 닉네임과 태그 중 하나로만 찾습니다.");
		}
	}
}
