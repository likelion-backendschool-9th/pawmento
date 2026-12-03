package com.pawmento.report.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.pawmento.report.application.port.out.LockReportSnapshotMediaPort;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class ReportSnapshotMediaLockAdapter implements LockReportSnapshotMediaPort {

	private final EntityManager entityManager;

	@Override
	public void lockShared(Long assetId) {
		entityManager.createNativeQuery("""
				select 1 from pg_advisory_xact_lock_shared(hashtextextended('report-media:' || cast(:assetId as text), 0))
				""", Integer.class)
			.setParameter("assetId", assetId)
			.getSingleResult();
	}

}
