package com.pawmento.member.adapter.out.mail;

import java.net.IDN;
import java.util.Locale;

import com.pawmento.member.application.exception.VerificationMailUnavailableException;

// 메일 서버(SMTP)는 영문 도메인만 받는다. 받는 사람 주소의 도메인만 국제화 도메인 영문 표기로 바꿔 넘긴다
// (example.भारत → example.xn--h2brj9c). 아이디와 저장된 주소는 그대로 둔다 (#1050 리뷰)
final class MailRecipients {

	private MailRecipients() {
	}

	static String toAscii(String email) {
		int at = email.lastIndexOf('@');
		String local = email.substring(0, at + 1);
		String domain = email.substring(at + 1);
		// 메일 라이브러리는 기본 설정에서 영문이 아닌 글자를 하위 8비트만 잘라 보낸다(qa@視.example → qa@a.example).
		// 아이디에 영문이 아닌 글자가 있으면 다른 주소로 갈 수 있어 보내지 않는다 (#1050 리뷰)
		if (!isAscii(local)) {
			throw unsendable();
		}
		if (isAscii(domain)) {
			return email;
		}
		try {
			String ascii = IDN.toASCII(domain, IDN.ALLOW_UNASSIGNED);
			// 자바 IDN은 옛 규칙(IDNA2003)이라 ß를 ss로 바꾸는 등 다른 도메인을 만들 수 있다(straße → strasse).
			// 영문 표기를 되돌렸을 때 원래 도메인과 같을 때만 바꾼다 (#1050 리뷰)
			String back = IDN.toUnicode(ascii, IDN.ALLOW_UNASSIGNED);
			if (isAscii(ascii) && back.toLowerCase(Locale.ROOT).equals(domain.toLowerCase(Locale.ROOT))) {
				return local + ascii;
			}
		}
		catch (IllegalArgumentException e) {
			throw unsendable();
		}
		// 안전한 영문 주소로 바꿀 수 없으면 원래 주소를 넘기지 않고 발송을 멈춘다 (#1050 리뷰)
		throw unsendable();
	}

	private static boolean isAscii(String text) {
		return text.chars().allMatch(c -> c < 0x80);
	}

	private static VerificationMailUnavailableException unsendable() {
		return new VerificationMailUnavailableException(
				new IllegalArgumentException("메일 서버에 보낼 수 있는 영문 주소로 바꿀 수 없다"));
	}

}
