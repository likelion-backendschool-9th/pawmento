package com.pawmento.inquiry.application.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.pawmento.inquiry.application.port.in.AdminInquiryResult;
import com.pawmento.inquiry.application.port.out.LoadInquirySendersPort;
import com.pawmento.inquiry.application.port.out.LoadInquirySendersPort.Sender;
import com.pawmento.inquiry.application.port.out.LoadRevocationStatusesPort;
import com.pawmento.inquiry.domain.Inquiry;

import lombok.RequiredArgsConstructor;

// 문의에 보낸 회원의 닉네임·태그를 붙인다. 한 페이지의 회원을 한 번에 묻는다.
// 상세·답변 응답에는 저장 위치 삭제 작업의 지금 상태를 member에서 읽어 싣는다. 목록 항목에는 작업 상태가 없으므로 member를 부르지 않는다.
// 철회 처리 응답은 처리 당시 값이라 여기를 거치지 않는다 (#1019-R1)
@Component
@RequiredArgsConstructor
class AdminInquiryResults {
	private final LoadInquirySendersPort senders;
	private final LoadRevocationStatusesPort revocationStatuses;

	// 목록용. 작업 상태는 문의에 저장한 처리 당시 값 그대로이고 목록 응답에 실리지 않는다
	List<AdminInquiryResult> of(List<Inquiry> inquiries) {
		return map(inquiries, Map.of());
	}

	// 상세·답변용. 작업 ID가 있을 때만 member를 부른다
	AdminInquiryResult of(Inquiry inquiry) {
		Long revocationId = inquiry.isLocationWithdrawal() && inquiry.revocation() != null
				? inquiry.revocation().revocationId() : null;
		Map<Long, String> statuses = revocationId == null ? Map.of() : revocationStatuses.load(List.of(revocationId));
		return map(List.of(inquiry), statuses).get(0);
	}

	private List<AdminInquiryResult> map(List<Inquiry> inquiries, Map<Long, String> statuses) {
		if (inquiries.isEmpty()) return List.of();
		Map<Long, Sender> found = senders.load(inquiries.stream().map(Inquiry::memberId).distinct().toList());
		return inquiries.stream()
				.map(inquiry -> of(inquiry, found.getOrDefault(inquiry.memberId(), Sender.WITHDRAWN), statuses))
				.toList();
	}

	private static AdminInquiryResult of(Inquiry inquiry, Sender sender, Map<Long, String> statuses) {
		return new AdminInquiryResult(inquiry.id(), inquiry.category().name(), inquiry.title(), inquiry.content(),
				inquiry.memberId(), sender.nickname(), sender.tag(), sender.withdrawn(), inquiry.createdAt(),
				inquiry.status().name(), inquiry.answer(), inquiry.answeredBy(), inquiry.answeredAt(),
				inquiry.version(), locationRevocation(inquiry, statuses));
	}

	private static AdminInquiryResult.LocationRevocation locationRevocation(Inquiry inquiry,
			Map<Long, String> statuses) {
		if (!inquiry.isLocationWithdrawal()) return null;
		var revocation = inquiry.revocation();
		boolean erase = Boolean.TRUE.equals(inquiry.eraseStoredLocations());
		if (revocation == null) return new AdminInquiryResult.LocationRevocation(erase, null, null, null, null, null);
		// member에 작업이 없으면(회원 하드 삭제 때뿐) 문의에 저장한 처리 당시 값을 그대로 돌려준다
		String status = revocation.revocationId() == null ? revocation.revocationStatus()
				: statuses.getOrDefault(revocation.revocationId(), revocation.revocationStatus());
		return new AdminInquiryResult.LocationRevocation(erase, revocation.outcome().name(), revocation.processedAt(),
				revocation.processedBy(), revocation.revocationId(), status);
	}
}
