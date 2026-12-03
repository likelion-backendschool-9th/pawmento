package com.pawmento.report.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface ReportSnapshotAttachmentJpaRepository extends JpaRepository<ReportSnapshotAttachmentJpaEntity, Long> {

	boolean existsByAssetId(Long assetId);
}
