package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 해제·메일 다시 보내기의 정지가 그 회원의 지금 정지가 아니다(해제됨, 기간 끝남, 다른 정지) (#1017-R2·R7)
public class MemberSuspensionChangedException extends StateConflictException {

	public MemberSuspensionChangedException() {
		super("이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요.");
	}
}
