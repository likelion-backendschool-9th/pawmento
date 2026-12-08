package com.pawmento.report.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ReportJpaRepository extends JpaRepository<ReportJpaEntity, Long> {

	Optional<ReportJpaEntity> findFirstByTargetTypeAndTargetIdAndReporterIdOrderByIdDesc(String targetType,
			Long targetId, Long reporterId);

	// 운영 목록: ix_reports_status_id(status, id DESC)를 탄다
	List<ReportJpaEntity> findByStatusOrderByIdDesc(String status, Limit limit);

	List<ReportJpaEntity> findByStatusAndIdLessThanOrderByIdDesc(String status, Long beforeId, Limit limit);

	// 회원 관련 신고(#748-R2): ix_reports_reporter_id와 ix_reports_target_author_id를 BitmapOr로 합쳐 읽는다
	@Query("""
			select r from ReportJpaEntity r
			where r.reporterId = :memberId or r.targetAuthorId = :memberId
			order by r.id desc
			""")
	List<ReportJpaEntity> findOfMember(@Param("memberId") Long memberId, Limit limit);

	@Query("""
			select r from ReportJpaEntity r
			where (r.reporterId = :memberId or r.targetAuthorId = :memberId) and r.id < :beforeId
			order by r.id desc
			""")
	List<ReportJpaEntity> findOfMemberBefore(@Param("memberId") Long memberId, @Param("beforeId") Long beforeId,
			Limit limit);

	@Query("""
			select r.status as status, count(r) as reportCount
			from ReportJpaEntity r
			group by r.status
			""")
	List<StatusCount> countByStatus();

	interface StatusCount {

		String getStatus();

		long getReportCount();

	}

	// #155-S35 그 회원 글에 대한 신고의 보관본을 비운다. 관리자가 먼저 읽어 둔 신고를 저장하면
	// 옛 보관본으로 되살리지 않고 @Version 충돌로 거절되도록 버전을 올린다
	@Modifying(flushAutomatically = true)
	@Query("""
			update ReportJpaEntity r
			set r.snapshotTitle = null, r.snapshotBody = null, r.snapshotClearedAt = :clearedAt, r.version = r.version + 1
			where r.targetAuthorId = :targetAuthorId and r.snapshotClearedAt is null
			""")
	int clearSnapshotsOfAuthor(@Param("targetAuthorId") Long targetAuthorId, @Param("clearedAt") Instant clearedAt);

}
