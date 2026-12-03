package com.pawmento.member.adapter.in.web;

import com.pawmento.member.application.port.in.MemberResult;

// consentRequired가 true면 화면은 동의 화면으로 보낸다 (#506-S5·S12).
// 막기가 꺼져 있으면 항상 false다. 켜기 전에 화면이 동의 화면으로 끌고 가지 않게 한다 (#532 리뷰)
// locationConsentRequired는 막기 설정과 상관없이 그대로 보낸다. 화면은 위치 기능에 들어갈 때 이 값으로 동의 시트를 띄운다 (#506-S13)
public record MemberResponse(Long id, String email, String nickname, String tag, String role,
		boolean consentRequired, boolean locationConsentRequired) {

	static MemberResponse from(MemberResult result, boolean consentGateEnabled) {
		return new MemberResponse(result.id(), result.email(), result.nickname(), result.tag(), result.role(),
				consentGateEnabled && result.consentRequired(), result.locationConsentRequired());
	}

}
