package com.pawmento.inquiry.domain;

// 문의 유형 (#956-R1). 위치 철회(LOCATION_WITHDRAWAL)는 4단계에서 설정 스위치 뒤로 연다
public enum InquiryCategory {
	SERVICE, BUG, ACCOUNT, LOCATION_WITHDRAWAL, ETC;

	static final String MESSAGE = "문의 유형을 선택해 주세요.";

	// 1단계는 위치 철회를 받지 않는다 (#956 작업 순서 1)
	public static InquiryCategory acceptForSubmit(String value) {
		if (value == null) throw new InvalidInquiryException(MESSAGE);
		for (InquiryCategory category : values()) {
			if (category.name().equals(value) && category != LOCATION_WITHDRAWAL) return category;
		}
		throw new InvalidInquiryException(MESSAGE);
	}
}
