package com.pawmento.report.application.port.out;

import java.time.Instant;

public interface DecideReportPort {

	/**
	 * id·기대 버전이 맞고 아직 PENDING일 때만 상태·처리자·시각·메모를 쓰고 버전을 1 올린다.
	 * 바뀐 행이 없으면 false다. 그 사이 다른 처리가 커밋된 것이다 (#92 처리 저장과 순서 5)
	 */
	boolean decide(Long reportId, Long expectedVersion, String status, Long processedBy, Instant processedAt,
			String resolutionNote);

}
