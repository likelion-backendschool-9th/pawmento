package com.pawmento.report.adapter.out.persistence;

import java.time.Instant;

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

	// #649 처리·기각한 지 1년 지난 신고의 이미지 참조. 조건은 ReportJpaRepository.clearSnapshotsOfDecidedBefore와 같다
	@Modifying
	@Query("""
			delete from ReportSnapshotAttachmentJpaEntity a
			where a.report.id in (
				select r.id from ReportJpaEntity r
				where r.status in ('RESOLVED', 'DISMISSED') and coalesce(r.processedAt, r.createdAt) <= :cutoff
			)
			""")
	void deleteSnapshotsOfDecidedBefore(@Param("cutoff") Instant cutoff);
}
