package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 지난 발송 시도의 결과가 없다. 메일이 이미 갔을 수 있어, 관리자가 중복을 감수하고 다시 보내기로 할 때만 보낸다 (#1017-R7, PR #1040 리뷰)
public class SuspensionNoticeInDoubtException extends StateConflictException {

	public SuspensionNoticeInDoubtException() {
		super("안내 메일이 갔는지 확인하지 못했어요. 회원이 이미 받았을 수 있어요. 그래도 보내려면 한 번 더 확인해 주세요.");
	}
}
