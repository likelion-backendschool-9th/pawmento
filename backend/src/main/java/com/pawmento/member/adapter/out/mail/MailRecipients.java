package com.pawmento.member.adapter.out.mail;

import java.net.IDN;
import java.util.Locale;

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
		String domain = email.substring(at + 1);
		if (domain.chars().allMatch(c -> c < 0x80)) {
			return email;
		}
		String ascii;
		try {
			ascii = IDN.toASCII(domain, IDN.ALLOW_UNASSIGNED);
		}
		catch (IllegalArgumentException e) {
			// 바꿀 수 없는 도메인이면 그대로 넘겨, 발송 실패(503)로 끝나게 한다
			return email;
		}
		// 자바 IDN은 옛 규칙(IDNA2003)이라 ß를 ss로 바꾸는 등 다른 도메인을 만들 수 있다(straße → strasse).
		// 영문 표기를 되돌렸을 때 원래 도메인과 같을 때만 바꿔, 메일이 다른 곳으로 가지 않게 한다 (#1050 리뷰)
		String back = IDN.toUnicode(ascii, IDN.ALLOW_UNASSIGNED);
		if (!back.toLowerCase(Locale.ROOT).equals(domain.toLowerCase(Locale.ROOT))) {
			return email;
		}
		return email.substring(0, at + 1) + ascii;
	}

}
