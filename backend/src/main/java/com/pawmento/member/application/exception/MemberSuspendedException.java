package com.pawmento.member.application.exception;

import java.time.Instant;

// 정지 중인 회원이 남에게 보이는 쓰기를 하려 한다 (#1017-R3). community·report가 member 입력 포트로 확인하면 이 예외가 그대로 올라간다.
// 끝나는 시각·사유를 담고, 문구는 문의 이메일 설정을 아는 웹 어댑터(MemberExceptionHandler)가 만든다
public class MemberSuspendedException extends RuntimeException {

	private final Instant endsAt;

	private final String reason;

	public MemberSuspendedException(Instant endsAt, String reason) {
		super("이용이 제한된 계정입니다.");
		this.endsAt = endsAt;
		this.reason = reason;
	}

	public Instant endsAt() {
		return endsAt;
	}

	public String reason() {
		return reason;
	}

}
