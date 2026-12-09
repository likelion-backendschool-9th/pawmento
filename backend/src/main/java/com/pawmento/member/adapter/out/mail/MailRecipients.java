package com.pawmento.member.adapter.out.mail;

import java.net.IDN;

// 메일 서버(SMTP)는 영문 도메인만 받는다. 받는 사람 주소의 도메인만 국제화 도메인 영문 표기로 바꿔 넘긴다
// (example.भारत → example.xn--h2brj9c). 아이디와 저장된 주소는 그대로 둔다 (#1050 리뷰)
final class MailRecipients {

	private MailRecipients() {
	}

	static String toAscii(String email) {
		int at = email.lastIndexOf('@');
		if (at < 0) {
			return email;
		}
		try {
			return email.substring(0, at + 1) + IDN.toASCII(email.substring(at + 1), IDN.ALLOW_UNASSIGNED);
		}
		catch (IllegalArgumentException e) {
			// 바꿀 수 없는 도메인이면 그대로 넘겨, 발송 실패(503)로 끝나게 한다
			return email;
		}
	}

}
