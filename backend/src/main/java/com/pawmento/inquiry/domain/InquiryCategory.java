package com.pawmento.inquiry.domain;

// 문의 유형 (#956-R1). 위치 철회(LOCATION_WITHDRAWAL)는 설정 스위치가 켜졌을 때만 받는다 (#956 작업 순서 4)
public enum InquiryCategory {
	SERVICE, BUG, ACCOUNT, LOCATION_WITHDRAWAL, ETC;

	static final String MESSAGE = "문의 유형을 선택해 주세요.";

	public static InquiryCategory acceptForSubmit(String value, boolean locationWithdrawalEnabled) {
		if (value == null) throw new InvalidInquiryException(MESSAGE);
		for (InquiryCategory category : values()) {
			if (!category.name().equals(value)) continue;
			if (category == LOCATION_WITHDRAWAL && !locationWithdrawalEnabled) break;
			return category;
		}
		throw new InvalidInquiryException(MESSAGE);
	}
}
