package com.pawmento.member.application.service;

import java.time.Instant;
import java.util.Optional;

import com.pawmento.member.domain.Member;

// 정지는 회원 기본 조회(#665-R1)와 같은 대상에만 건다. 탈퇴하지 않았거나 보관 기한 안의 탈퇴 회원이다 (#1017-R1)
final class MemberSuspensionTargets {

	private MemberSuspensionTargets() {
	}

	static Optional<Member> visible(Optional<Member> member, Instant now) {
		return member.filter(found -> !found.isWithdrawn() || found.isRestorableAt(now));
	}
}
