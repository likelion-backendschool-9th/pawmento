package com.pawmento.inquiry.application.port.out;

import com.pawmento.inquiry.domain.Inquiry;

public interface SaveInquiryPort {
	Inquiry save(Inquiry inquiry);
}
