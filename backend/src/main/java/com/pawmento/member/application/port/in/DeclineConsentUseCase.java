package com.pawmento.member.application.port.in;

// 동의 화면에서 "동의하지 않음"을 누른다. 막 가입한 회원(동의 대기 0)만 바로 지우고, 나머지는 그대로 둔다 (#506-S10)
public interface DeclineConsentUseCase {

	void decline(Long memberId);

}
