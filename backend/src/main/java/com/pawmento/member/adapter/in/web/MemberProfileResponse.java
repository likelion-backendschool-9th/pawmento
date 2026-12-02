package com.pawmento.member.adapter.in.web;

import com.pawmento.member.application.port.in.MemberProfileResult;

// 다른 회원에게 보여 주는 공개 정보. 이메일·역할은 넣지 않는다 (#361-S1)
record MemberProfileResponse(Long memberId, String nickname, String tag) {

	static MemberProfileResponse from(MemberProfileResult result) {
		return new MemberProfileResponse(result.memberId(), result.nickname(), result.tag());
	}
}
