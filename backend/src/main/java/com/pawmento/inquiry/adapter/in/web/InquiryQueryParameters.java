package com.pawmento.inquiry.adapter.in.web;

import static com.pawmento.inquiry.adapter.in.web.exception.InvalidInquiryRequestException.PAGE;
import static com.pawmento.inquiry.adapter.in.web.exception.InvalidInquiryRequestException.STATUS;

import java.util.Map;
import java.util.Set;

import com.pawmento.global.web.RawQuery;
import com.pawmento.inquiry.adapter.in.web.exception.InvalidInquiryRequestException;
import com.pawmento.inquiry.application.port.in.InquiryPage;

// 문의 목록의 page·status. 화면은 모르는 값을 고쳐서 보내므로 서버는 틀린 값을 400으로 거절한다 (#956-R2·R3)
final class InquiryQueryParameters {
	private static final Set<String> STATUSES = Set.of("WAITING", "ANSWERED", "CLOSED");

	private final Map<String, String> values;

	private InquiryQueryParameters(String raw, Set<String> accepted) {
		this.values = RawQuery.parse(raw, accepted,
				(key, problem) -> new InvalidInquiryRequestException("status".equals(key) ? STATUS : PAGE));
	}

	static int myPage(String raw) {
		return new InquiryQueryParameters(raw, Set.of("page")).page();
	}

	static InquiryQueryParameters admin(String raw) {
		return new InquiryQueryParameters(raw, Set.of("status", "page"));
	}

	String status() {
		String status = values.get("status");
		if (status != null && !STATUSES.contains(status)) throw new InvalidInquiryRequestException(STATUS);
		return status;
	}

	int page() {
		String page = values.get("page");
		if (page == null) return 0;
		if (!page.matches("[0-9]{1,10}")) throw new InvalidInquiryRequestException(PAGE);
		long value = Long.parseLong(page);
		// int 범위여도 page × 20이 int를 넘으면 JPA가 오프셋을 거부해 500이 되므로 여기서 막는다 (PR #976 리뷰)
		if (value > InquiryPage.MAX_PAGE) throw new InvalidInquiryRequestException(PAGE);
		return (int) value;
	}
}
