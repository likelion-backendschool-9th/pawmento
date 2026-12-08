package com.pawmento.inquiry.application.port.in;

public interface ListAdminInquiriesUseCase {
	InquiryPage<AdminInquiryResult> list(ListAdminInquiriesQuery query);
}
