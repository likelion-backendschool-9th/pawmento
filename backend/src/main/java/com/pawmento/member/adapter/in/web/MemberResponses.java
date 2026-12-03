package com.pawmento.member.adapter.in.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.in.MemberResult;

// 컨트롤러가 회원 응답을 만들 때 막기 설정(pawmento.member.consent-gate.enabled)을 함께 반영한다 (#532 리뷰)
@Component
class MemberResponses {

	private final boolean consentGateEnabled;

	MemberResponses(@Value("${pawmento.member.consent-gate.enabled:false}") boolean consentGateEnabled) {
		this.consentGateEnabled = consentGateEnabled;
	}

	MemberResponse of(MemberResult result) {
		return MemberResponse.from(result, consentGateEnabled);
	}
}
