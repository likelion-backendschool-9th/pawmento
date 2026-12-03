package com.pawmento.member.application.port.in;

// consent가 null이면 이 기능 전의 화면이다. 거절하지 않고 동의 버전 없이(null) 가입한다 (#506-S3)
public record SignUpMemberCommand(String email, String rawPassword, String nickname, String verificationToken,
		SignUpConsent consent) {
}
