package com.pawmento.report.application.port.out;

import java.time.Instant;
import java.util.List;

public interface FindMemberReportPagePort {
	/**
	 * 회원이 신고자이거나 신고 대상 작성자인 신고를 상태와 상관없이 ID 내림차순으로 최대 size건 돌려준다.
	 * beforeReportId가 있으면 그보다 작은 ID만 읽는다. hasMore는 마지막 항목 뒤에 더 있는지다 (#748-R2)
	 */
	MemberMatch findOfMember(MemberCriteria criteria);

	record MemberCriteria(Long memberId, int size, Long beforeReportId) {
	}

	record MemberMatch(List<MemberItem> items, boolean hasMore) {
	}

	// processedAt은 처리 시각 컬럼이 생기기 전까지 늘 null이다 (#748 작업 순서)
	record MemberItem(Long reportId, Long reporterId, String status, String reasonType, String targetType,
			Instant createdAt, Instant processedAt) {
	}
}
