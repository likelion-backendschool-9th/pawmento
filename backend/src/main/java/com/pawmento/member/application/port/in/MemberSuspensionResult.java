package com.pawmento.member.application.port.in;

import java.time.Instant;

import com.pawmento.member.domain.MemberSuspension;

// 관리자에게 보이는 정지 한 건 (#1017-R1·R2·R4). 회원 이메일은 담지 않는다.
// 안내 메일은 시도 시각 뒤 결과 시각이 없으면 보내는 중이거나 결과를 모르는 상태다 (#1017-R7)
public record MemberSuspensionResult(Long suspensionId, Instant startsAt, Instant endsAt, String reason,
		Long suspendedBy, Instant liftedAt, Long liftedBy, String liftReason, Instant noticeAttemptedAt, Instant noticeSentAt,
		Instant noticeFailedAt) {

	public static MemberSuspensionResult from(MemberSuspension suspension) {
		return new MemberSuspensionResult(suspension.id(), suspension.startsAt(), suspension.endsAt(),
				suspension.reason(), suspension.suspendedBy(), suspension.liftedAt(), suspension.liftedBy(),
				suspension.liftReason(), suspension.noticeAttemptedAt(), suspension.noticeSentAt(), suspension.noticeFailedAt());
	}
}
