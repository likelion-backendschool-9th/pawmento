package com.pawmento.inquiry.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.inquiry.application.port.in.AdminInquiryResult;
import com.pawmento.inquiry.application.port.in.InquiryPage;
import com.pawmento.inquiry.application.port.in.ListAdminInquiriesQuery;
import com.pawmento.inquiry.application.port.in.ListAdminInquiriesUseCase;
import com.pawmento.inquiry.application.port.out.CheckInquiryAdminAccessPort;
import com.pawmento.inquiry.application.port.out.LoadInquiryPagePort;
import com.pawmento.inquiry.domain.InquiryStatus;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ListAdminInquiriesService implements ListAdminInquiriesUseCase {
	private final CheckInquiryAdminAccessPort access;
	private final LoadInquiryPagePort inquiries;
	private final AdminInquiryResults results;

	@Override
	@Transactional(readOnly = true)
	public InquiryPage<AdminInquiryResult> list(ListAdminInquiriesQuery query) {
		access.requireAdmin(query.adminId());
		// 웹 어댑터가 모르는 값을 400으로 걸러 여기에는 null(전체)이나 상태 이름만 온다
		InquiryStatus status = query.status() == null ? null : InquiryStatus.valueOf(query.status());
		var slice = inquiries.forAdmin(status, query.page(), InquiryPaging.SIZE);
		return InquiryPaging.page(slice, query.page(), results::of);
	}
}
