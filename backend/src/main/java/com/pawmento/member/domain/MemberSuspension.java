package com.pawmento.member.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

// 관리자가 건 회원 기간 정지 한 건 (#1017). 지금 정지는 해제되지 않았고 끝나는 시각 전인 정지다.
// 기간이 지나도 행을 바꾸지 않는다. 끝났는지는 읽을 때 시각으로 본다 (#1017-R3).
// 안내 메일은 보내기 전에 시도 시각(noticeAttemptedAt)을 먼저 남기고, 보낸 뒤 결과 시각(noticeSentAt·noticeFailedAt)을 남긴다.
// 새 시도를 남길 때 이전 실패 시각을 지우므로 결과 시각은 언제나 마지막 시도의 결과다. 시각끼리 비교하지 않아서
// 서버 사이 시계가 어긋나도 이전 실패가 새 시도를 실패로 정하지 않는다.
// 시도 뒤 결과가 없으면 메일이 갔는지 모르는 상태다 (#1017-R7, PR #1040 리뷰)
public record MemberSuspension(Long id, Long memberId, Instant startsAt, Instant endsAt, String reason,
		Long suspendedBy, Instant liftedAt, Long liftedBy, String liftReason, Instant noticeAttemptedAt,
		Instant noticeSentAt, Instant noticeFailedAt) {

	public static final int MAX_DAYS = 365;

	public static final int REASON_MAX_LENGTH = 500;

	public enum NoticeState {
		// 아직 보내려 한 적이 없다
		NONE,
		SENT,
		// 마지막 시도가 실패한 것을 확인했다
		FAILED,
		// 마지막 시도의 결과가 없다. 보내는 중이거나, 보낸 뒤 결과를 남기지 못했다
		IN_DOUBT
	}

	// 형식 검증은 관리자 요청이 먼저 한다. 여기서는 부르는 쪽 실수만 막는다
	public static MemberSuspension start(Long memberId, int days, String reason, Long suspendedBy, Instant now) {
		if (days < 1 || days > MAX_DAYS) {
			throw new IllegalArgumentException("정지 기간은 1~365일입니다.");
		}
		Instant startsAt = stored(now);
		return new MemberSuspension(null, memberId, startsAt, startsAt.plus(Duration.ofDays(days)), requireReason(reason),
				suspendedBy, null, null, null, null, null, null);
	}

	public boolean isActiveAt(Instant now) {
		return liftedAt == null && endsAt.isAfter(now);
	}

	public NoticeState noticeState() {
		if (noticeSentAt != null) {
			return NoticeState.SENT;
		}
		if (noticeAttemptedAt == null) {
			return NoticeState.NONE;
		}
		return noticeFailedAt != null ? NoticeState.FAILED : NoticeState.IN_DOUBT;
	}

	public MemberSuspension lift(Long by, String reason, Instant now) {
		return new MemberSuspension(id, memberId, startsAt, endsAt, this.reason, suspendedBy, stored(now), by,
				requireReason(reason), noticeAttemptedAt, noticeSentAt, noticeFailedAt);
	}

	// 이전 시도의 실패 시각을 지운다. 이 시도의 결과는 이 시도가 다시 남긴다
	public MemberSuspension noticeAttempted(Instant at) {
		return new MemberSuspension(id, memberId, startsAt, endsAt, reason, suspendedBy, liftedAt, liftedBy, liftReason,
				stored(at), noticeSentAt, null);
	}

	public MemberSuspension noticeSent(Instant at) {
		return new MemberSuspension(id, memberId, startsAt, endsAt, reason, suspendedBy, liftedAt, liftedBy, liftReason,
				noticeAttemptedAt, stored(at), noticeFailedAt);
	}

	public MemberSuspension noticeFailed(Instant at) {
		return new MemberSuspension(id, memberId, startsAt, endsAt, reason, suspendedBy, liftedAt, liftedBy, liftReason,
				noticeAttemptedAt, noticeSentAt, stored(at));
	}

	// DB(PostgreSQL timestamp)는 마이크로초까지 저장한다. 응답과 다시 읽은 값이 같도록 저장 전에 맞춘다
	private static Instant stored(Instant at) {
		return at.truncatedTo(ChronoUnit.MICROS);
	}

	private static String requireReason(String reason) {
		String stripped = reason == null ? "" : reason.strip();
		if (stripped.isEmpty() || stripped.length() > REASON_MAX_LENGTH) {
			throw new IllegalArgumentException("사유는 앞뒤 공백을 뺀 1~500자입니다.");
		}
		return stripped;
	}
}
