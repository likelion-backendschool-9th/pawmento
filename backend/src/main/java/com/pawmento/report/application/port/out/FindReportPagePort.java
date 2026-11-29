package com.pawmento.report.application.port.out;

import java.time.Instant;
import java.util.List;

public interface FindReportPagePort {
	/**
	 * Returns at most criteria.size() reports of the requested status, in descending ID order.
	 * When present, beforeReportId is an exclusive upper bound.
	 * hasMore indicates that another report matches beyond the last returned item.
	 */
	Match find(Criteria criteria);

	record Criteria(String status, int size, Long beforeReportId) {
	}

	record Match(List<Item> items, boolean hasMore) {
	}

	// 신고 테이블의 값만 담는다. 대상의 현재 상태는 FindTargetStatesPort가 붙인다
	record Item(Long reportId, String targetType, Long targetId, String status, String reasonType,
			Instant createdAt, String snapshotTitle, boolean snapshotExpired) {
	}
}
