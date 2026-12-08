package com.pawmento.inquiry.domain;

// ACCEPTED 철회함, ON_HOLD 접수 뒤 재동의라 처리 보류, MEMBER_NOT_FOUND 탈퇴했거나 없는 회원이라 종료 (#956-R6)
public enum InquiryRevocationOutcome {
	ACCEPTED, ON_HOLD, MEMBER_NOT_FOUND
}
