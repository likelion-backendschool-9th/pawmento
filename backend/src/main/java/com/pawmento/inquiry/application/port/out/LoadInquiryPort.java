package com.pawmento.inquiry.application.port.out;

import java.util.Optional;

import com.pawmento.inquiry.domain.Inquiry;

public interface LoadInquiryPort {
	Optional<Inquiry> findById(Long inquiryId);
}
