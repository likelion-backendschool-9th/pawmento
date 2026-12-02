package com.pawmento.member.domain;

// 가입 때 받는 동의 항목. 지금은 모두 필수다 (#506-R1)
public enum ConsentItem {

	// 서비스 이용약관
	TERMS_OF_SERVICE,
	// 개인정보 수집·이용
	PRIVACY,
	// 만 14세 이상 확인
	AGE_14,
	// 위치정보 이용약관
	LOCATION

}
