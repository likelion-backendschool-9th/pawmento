package com.pawmento.inquiry.application.port.in;

public interface SubmitInquiryUseCase {
	MyInquiryResult submit(SubmitInquiryCommand command);
}
