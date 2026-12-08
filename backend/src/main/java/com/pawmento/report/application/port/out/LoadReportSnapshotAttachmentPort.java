package com.pawmento.report.application.port.out;

import java.util.List;

public interface LoadReportSnapshotAttachmentPort {

	boolean existsByAssetId(Long assetId);

	// 신고 하나의 스냅샷 이미지 id를 신고 당시 순서(sort_order)대로 준다 (#865-R1)
	List<Long> findAssetIds(Long reportId);

	// 보관본이 정리되지 않은 그 신고의 스냅샷이 이 이미지를 가리키는지 본다 (#865-R2)
	boolean existsInSnapshot(Long reportId, Long assetId);
}
