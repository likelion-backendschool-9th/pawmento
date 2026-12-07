package com.pawmento.member.application.port.in;

import java.time.Instant;

import com.pawmento.member.domain.Member;

// 관리자 화면이 보는 회원 기본 정보. 이메일·역할은 담지 않는다 (#665, #883). status는 ACTIVE·WITHDRAWN
public record AdminMemberResult(Long memberId, String nickname, String tag, Instant createdAt, String status) {

	public static AdminMemberResult from(Member member) {
		return new AdminMemberResult(member.getId(), member.getNickname(), member.getTag(), member.getCreatedAt(),
				member.getStatus().name());
	}
}
