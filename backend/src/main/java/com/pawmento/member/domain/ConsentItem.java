package com.pawmento.member.domain;

// 가입 때 받는 동의 항목. 위치정보는 선택이고 나머지는 필수다(ConsentPolicy.requiredItems) (#506-R1, R6)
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
