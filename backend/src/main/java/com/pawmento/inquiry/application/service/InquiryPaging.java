package com.pawmento.inquiry.application.service;

import java.util.List;
import java.util.function.Function;

import com.pawmento.inquiry.application.port.in.InquiryPage;
import com.pawmento.inquiry.application.port.out.LoadInquiryPagePort.Slice;
import com.pawmento.inquiry.domain.Inquiry;

final class InquiryPaging {
	static final int SIZE = InquiryPage.SIZE;

	private InquiryPaging() {
	}

	static <T> InquiryPage<T> page(Slice slice, int page, Function<List<Inquiry>, List<T>> map) {
		long total = slice.totalElements();
		return new InquiryPage<>(map.apply(slice.items()), page, SIZE, total, (total + SIZE - 1) / SIZE);
	}
}
