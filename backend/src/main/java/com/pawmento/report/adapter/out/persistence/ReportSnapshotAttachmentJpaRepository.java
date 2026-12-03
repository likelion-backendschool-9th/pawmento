package com.pawmento.report.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ReportSnapshotAttachmentJpaRepository extends JpaRepository<ReportSnapshotAttachmentJpaEntity, Long> {

	boolean existsByAssetId(Long assetId);

	@Modifying
	@Query("""
			delete from ReportSnapshotAttachmentJpaEntity a
			where a.report.id in (
				select r.id from ReportJpaEntity r where r.targetAuthorId = :targetAuthorId
			)
			""")
	void deleteSnapshotsOfAuthor(@Param("targetAuthorId") Long targetAuthorId);
}
