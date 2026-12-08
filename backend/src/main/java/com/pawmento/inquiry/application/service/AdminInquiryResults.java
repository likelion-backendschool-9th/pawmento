package com.pawmento.inquiry.application.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.pawmento.inquiry.application.port.in.AdminInquiryResult;
import com.pawmento.inquiry.application.port.out.LoadInquirySendersPort;
import com.pawmento.inquiry.application.port.out.LoadInquirySendersPort.Sender;
import com.pawmento.inquiry.domain.Inquiry;

import lombok.RequiredArgsConstructor;

// 문의에 보낸 회원의 닉네임·태그를 붙인다. 한 페이지의 회원을 한 번에 묻는다
@Component
@RequiredArgsConstructor
class AdminInquiryResults {
	private final LoadInquirySendersPort senders;

	List<AdminInquiryResult> of(List<Inquiry> inquiries) {
		if (inquiries.isEmpty()) return List.of();
		Map<Long, Sender> found = senders.load(inquiries.stream().map(Inquiry::memberId).distinct().toList());
		return inquiries.stream().map(inquiry -> of(inquiry, found.getOrDefault(inquiry.memberId(), Sender.WITHDRAWN)))
				.toList();
	}

	AdminInquiryResult of(Inquiry inquiry) {
		return of(List.of(inquiry)).get(0);
	}

	private static AdminInquiryResult of(Inquiry inquiry, Sender sender) {
		return new AdminInquiryResult(inquiry.id(), inquiry.category().name(), inquiry.title(), inquiry.content(),
				inquiry.memberId(), sender.nickname(), sender.tag(), sender.withdrawn(), inquiry.createdAt(),
				inquiry.status().name(), inquiry.answer(), inquiry.answeredBy(), inquiry.answeredAt(),
				inquiry.version(), locationRevocation(inquiry));
	}

	private static AdminInquiryResult.LocationRevocation locationRevocation(Inquiry inquiry) {
		if (!inquiry.isLocationWithdrawal()) return null;
		var revocation = inquiry.revocation();
		boolean erase = Boolean.TRUE.equals(inquiry.eraseStoredLocations());
		if (revocation == null) return new AdminInquiryResult.LocationRevocation(erase, null, null, null, null, null);
		return new AdminInquiryResult.LocationRevocation(erase, revocation.outcome().name(), revocation.processedAt(),
				revocation.processedBy(), revocation.revocationId(), revocation.revocationStatus());
	}
}
