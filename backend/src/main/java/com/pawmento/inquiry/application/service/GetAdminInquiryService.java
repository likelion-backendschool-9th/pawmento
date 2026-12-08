package com.pawmento.inquiry.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.inquiry.application.exception.InquiryNotFoundException;
import com.pawmento.inquiry.application.port.in.AdminInquiryResult;
import com.pawmento.inquiry.application.port.in.GetAdminInquiryQuery;
import com.pawmento.inquiry.application.port.in.GetAdminInquiryUseCase;
import com.pawmento.inquiry.application.port.out.CheckInquiryAdminAccessPort;
import com.pawmento.inquiry.application.port.out.LoadInquiryPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GetAdminInquiryService implements GetAdminInquiryUseCase {
	private final CheckInquiryAdminAccessPort access;
	private final LoadInquiryPort inquiries;
	private final AdminInquiryResults results;

	@Override
	@Transactional(readOnly = true)
	public AdminInquiryResult get(GetAdminInquiryQuery query) {
		access.requireAdmin(query.adminId());
		return results.of(inquiries.findById(query.inquiryId()).orElseThrow(InquiryNotFoundException::new));
	}
}
