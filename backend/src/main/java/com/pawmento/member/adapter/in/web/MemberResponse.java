package com.pawmento.member.adapter.in.web;

import com.pawmento.member.application.port.in.MemberResult;

// consentRequired가 true면 화면은 동의 화면으로 보낸다 (#506-S5·S12)
public record MemberResponse(Long id, String email, String nickname, String tag, String role,
		boolean consentRequired) {
	static MemberResponse from(MemberResult result) {
		return new MemberResponse(result.id(), result.email(), result.nickname(), result.tag(), result.role(),
				result.consentRequired());
	}
}
