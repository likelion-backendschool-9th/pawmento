package com.pawmento.report.application.port.out;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

// 같은 대상(target_type, target_id)의 신고 (#1088). 목록의 대기 수, 상세의 다른 대기 신고, 묶어 처리할 신고를 읽는다
public interface FindSameTargetReportsPort {

	// 대상별 지금 PENDING 수. PENDING이 없는 대상은 맵에 없다
	Map<Target, Long> countPending(Collection<Target> targets);

	// 같은 대상의 PENDING 신고 중 excludeReportId를 뺀 것을 신고 ID 오름차순으로 limit건까지
	List<Pending> findPending(Target target, Long excludeReportId, int limit);

	// 묶어 처리할 신고. 없는 ID는 빠진다
	List<Pending> findAll(Collection<Long> reportIds);

	record Target(String type, Long id) {
	}

	record Pending(Long reportId, String targetType, Long targetId, Long reporterId, String status, Long version,
			String reasonType, Instant createdAt, Long snapshotTargetVersion) {

		public Target target() {
			return new Target(targetType, targetId);
		}
	}
}
