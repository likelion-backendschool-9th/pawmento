package com.pawmento.inquiry.domain;

// WAITING 답변 대기, ANSWERED 답변 완료, CLOSED 답변 없이 종료(4단계 위치 철회에서 쓴다)
public enum InquiryStatus {
	WAITING, ANSWERED, CLOSED;

	// 관리자 목록 필터. 모르는 값은 null을 돌려주고 호출하는 쪽이 400으로 바꾼다
	public static InquiryStatus find(String value) {
		for (InquiryStatus status : values()) {
			if (status.name().equals(value)) return status;
		}
		return null;
	}
}
