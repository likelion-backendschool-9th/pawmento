package com.pawmento.member.adapter.in.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

// 공개 프로필 조회 조건. 쿼리 문자열(?nickname=초코&tag=1234)로 받는다 (#361-S1)
record MemberProfileRequest(
		@NotBlank(message = "닉네임을 보내 주세요.")
		String nickname,

		@NotBlank(message = "태그를 보내 주세요.")
		@Pattern(regexp = "\\d{4}", message = "태그는 숫자 4자리입니다.")
		String tag) {
}
