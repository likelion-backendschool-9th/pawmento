package com.pawmento.inquiry.application.port.in;

public interface ListMyInquiriesUseCase {
	InquiryPage<MyInquiryResult> list(ListMyInquiriesQuery query);
}
