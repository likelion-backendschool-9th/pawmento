package com.pawmento.inquiry.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.inquiry.application.port.in.AdminInquiryResult;
import com.pawmento.inquiry.application.port.out.LoadInquirySendersPort;
import com.pawmento.inquiry.application.port.out.LoadRevocationStatusesPort;
import com.pawmento.inquiry.domain.Inquiry;
import com.pawmento.inquiry.domain.InquiryCategory;
import com.pawmento.inquiry.domain.InquiryRevocation;
import com.pawmento.inquiry.domain.InquiryRevocationOutcome;
import com.pawmento.inquiry.domain.InquiryStatus;

// 상세·답변은 작업 ID가 있을 때만 지금 상태를 읽고, 목록은 member를 부르지 않는다 (#1019-R1)
class AdminInquiryResultsTest {
	private static final Instant NOW = Instant.parse("2026-12-09T00:00:00Z");

	private final List<Collection<Long>> calls = new ArrayList<>();
	// 작업 50은 끝났다. 52는 member에 없다(회원 하드 삭제)
	private final LoadRevocationStatusesPort statuses = ids -> {
		calls.add(List.copyOf(ids));
		return ids.contains(50L) ? Map.of(50L, "COMPLETED") : Map.of();
	};
	private final LoadInquirySendersPort senders = ids -> Map.of();
	private final AdminInquiryResults results = new AdminInquiryResults(senders, statuses);

	@Test
	@DisplayName("#1019-S1 작업 ID가 있는 상세는 그 작업만 담아 member를 한 번 부르고 지금 상태를 싣는다. member에 없는 작업은 처리 당시 값이다")
	void detailReadsCurrentStatus() {
		AdminInquiryResult completed = results.of(withdrawal(4, true, accepted(50L, "PROCESSING")));
		assertThat(calls).containsExactly(List.of(50L));
		assertThat(completed.locationRevocation().revocationStatus()).isEqualTo("COMPLETED");

		AdminInquiryResult missing = results.of(withdrawal(6, true, accepted(52L, "PROCESSING")));
		assertThat(missing.locationRevocation().revocationStatus()).as("member에 없으면 처리 당시 값")
				.isEqualTo("PROCESSING");
	}

	@Test
	@DisplayName("#1019-S3 작업 ID가 없는 위치 철회 문의는 작업 ID·상태가 null이고 일반 문의는 null이며, 상세와 목록 모두 member를 부르지 않는다")
	void skipsMemberWithoutJobIds() {
		List<Inquiry> noJob = List.of(
				withdrawal(1, true, null),
				withdrawal(2, true, new InquiryRevocation(InquiryRevocationOutcome.MEMBER_NOT_FOUND, NOW, 9L, null,
						null)),
				withdrawal(3, false, accepted(null, null)));
		for (Inquiry inquiry : noJob) {
			AdminInquiryResult result = results.of(inquiry);
			assertThat(result.locationRevocation().revocationId()).isNull();
			assertThat(result.locationRevocation().revocationStatus()).isNull();
		}
		assertThat(results.of(general(7)).locationRevocation()).isNull();

		// 목록 항목에는 작업 상태가 없으므로 작업 ID가 있어도 부르지 않는다
		results.of(List.of(withdrawal(4, true, accepted(50L, "PROCESSING")), withdrawal(1, true, null), general(7)));

		assertThat(calls).isEmpty();
	}

	private static InquiryRevocation accepted(Long revocationId, String status) {
		return new InquiryRevocation(InquiryRevocationOutcome.ACCEPTED, NOW, 9L, revocationId, status);
	}

	private static Inquiry withdrawal(long id, boolean erase, InquiryRevocation revocation) {
		return new Inquiry(id, 100 + id, InquiryCategory.LOCATION_WITHDRAWAL, "위치정보 동의 철회 요청", "",
				InquiryStatus.WAITING, null, null, null, NOW, 0, erase, 1L,
				revocation == null ? null : UUID.randomUUID(), revocation);
	}

	private static Inquiry general(long id) {
		return new Inquiry(id, 100 + id, InquiryCategory.SERVICE, "제목", "내용", InquiryStatus.WAITING, null, null, null,
				NOW, 0, null, null, null, null);
	}
}
