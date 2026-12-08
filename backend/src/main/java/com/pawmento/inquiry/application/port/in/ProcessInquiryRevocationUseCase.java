package com.pawmento.inquiry.application.port.in;

// 관리자가 위치 철회 문의를 처리한다 (#956-R6). 이미 처리했으면 저장된 결과를 돌려준다
public interface ProcessInquiryRevocationUseCase {
	InquiryRevocationResult process(ProcessInquiryRevocationCommand command);
}
