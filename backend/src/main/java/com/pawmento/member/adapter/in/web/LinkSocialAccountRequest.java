package com.pawmento.member.adapter.in.web;

import jakarta.validation.constraints.NotBlank;

// 연결 완료 요청 (#109-R4). state가 없으면 400이 아니라 연결 요청 확인 실패(403)라 검사하지 않는다 (#109-S17)
record LinkSocialAccountRequest(
		@NotBlank(message = "인가 코드가 없습니다.")
		String code,
		String state,
		@NotBlank(message = "redirectUri가 없습니다.")
		String redirectUri) {

	// 인가 코드와 state는 로그에 남기지 않는다
	@Override
	public String toString() {
		return "LinkSocialAccountRequest[code=****, state=****, redirectUri=" + redirectUri + "]";
	}
}
