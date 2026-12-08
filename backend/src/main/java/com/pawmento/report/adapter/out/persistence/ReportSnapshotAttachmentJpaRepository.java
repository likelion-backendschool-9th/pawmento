package com.pawmento.report.adapter.out.persistence;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ReportSnapshotAttachmentJpaRepository extends JpaRepository<ReportSnapshotAttachmentJpaEntity, Long> {

	boolean existsByAssetId(Long assetId);

	// #865 신고 당시 순서대로. 정리한 보관본은 행이 지워져 빈 목록이다
	@Query("""
			select a.assetId from ReportSnapshotAttachmentJpaEntity a
			where a.report.id = :reportId
			order by a.sortOrder
			""")
	List<Long> findAssetIdsOf(@Param("reportId") Long reportId);

	// #865 정리 작업이 이미지 행을 함께 지우지만, 보관본 정리 표시도 함께 본다
	@Query("""
			select count(a) > 0 from ReportSnapshotAttachmentJpaEntity a
			where a.report.id = :reportId and a.assetId = :assetId and a.report.snapshotClearedAt is null
			""")
	boolean existsInLiveSnapshot(@Param("reportId") Long reportId, @Param("assetId") Long assetId);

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
