package com.pawmento.inquiry.application.port.in;

// 회원 하드 삭제 때 member가 부른다. 그 회원이 보낸 문의와 답변을 지운다 (#956-R5, #956-S7)
public interface PurgeInquiriesUseCase {
	void deleteWrittenBy(Long memberId);
}
