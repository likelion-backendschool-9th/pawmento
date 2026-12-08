package com.pawmento.inquiry.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.inquiry.application.port.in.InquiryPage;
import com.pawmento.inquiry.application.port.in.ListMyInquiriesQuery;
import com.pawmento.inquiry.application.port.in.ListMyInquiriesUseCase;
import com.pawmento.inquiry.application.port.in.MyInquiryResult;
import com.pawmento.inquiry.application.port.out.LoadInquiryPagePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ListMyInquiriesService implements ListMyInquiriesUseCase {
	private final LoadInquiryPagePort inquiries;

	@Override
	@Transactional(readOnly = true)
	public InquiryPage<MyInquiryResult> list(ListMyInquiriesQuery query) {
		var slice = inquiries.ofMember(query.memberId(), query.page(), InquiryPaging.SIZE);
		return InquiryPaging.page(slice, query.page(), items -> items.stream().map(MyInquiryResult::from).toList());
	}
}
