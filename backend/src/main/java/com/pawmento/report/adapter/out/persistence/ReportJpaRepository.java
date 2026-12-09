package com.pawmento.report.adapter.out.persistence;

import java.time.Instant;
import java.util.Collection;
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

	// #92 처리 저장과 순서 5: 읽은 뒤 다른 처리가 먼저 커밋됐으면 바뀐 행이 없다. 같은 행을 기다린 갱신도 커밋 뒤 조건을 다시 본다.
	// #1088-R1 대상별 PENDING 수. ix_reports_target_reporter의 앞 두 열로 읽는다
	@Query("""
			select r.targetType as targetType, r.targetId as targetId, count(r) as reportCount
			from ReportJpaEntity r
			where r.status = 'PENDING' and r.targetType = :targetType and r.targetId in :targetIds
			group by r.targetType, r.targetId
			""")
	List<TargetCount> countPendingOfTargets(@Param("targetType") String targetType,
			@Param("targetIds") Collection<Long> targetIds);

	interface TargetCount {
		String getTargetType();

		Long getTargetId();

		Long getReportCount();
	}

	// #1088-R2 같은 대상의 PENDING 신고 중 한 건을 뺀 것, 신고 ID 오름차순
	@Query("""
			select r from ReportJpaEntity r
			where r.status = 'PENDING' and r.targetType = :targetType and r.targetId = :targetId and r.id <> :excludeId
			order by r.id asc
			""")
	List<ReportJpaEntity> findPendingOfTarget(@Param("targetType") String targetType, @Param("targetId") Long targetId,
			@Param("excludeId") Long excludeId, Limit limit);

	// #1088-R3 하드 삭제의 보관본 정리 전에 그 회원 글의 신고를 신고 ID 오름차순으로 잠근다. 일괄 UPDATE만으로는
	// 행을 잠그는 순서가 정해지지 않아, 신고 ID 오름차순으로 잠그는 묶어 처리와 서로 다른 순서로 잠그면 교착이 된다
	@Query(value = """
			select id from reports
			where target_author_id = :targetAuthorId and snapshot_cleared_at is null
			order by id
			for update
			""", nativeQuery = true)
	List<Long> lockUnclearedOfAuthor(@Param("targetAuthorId") Long targetAuthorId);

	// 이 트랜잭션에서 읽어 둔 신고를 비워 처리 뒤 상세가 새 값을 읽게 한다
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update ReportJpaEntity r
			set r.status = :status, r.processedBy = :processedBy, r.processedAt = :processedAt,
			  r.resolutionNote = :resolutionNote, r.version = r.version + 1
			where r.id = :id and r.version = :expectedVersion and r.status = 'PENDING'
			""")
	int decide(@Param("id") Long id, @Param("expectedVersion") Long expectedVersion, @Param("status") String status,
			@Param("processedBy") Long processedBy, @Param("processedAt") Instant processedAt,
			@Param("resolutionNote") String resolutionNote);

	// #155-S35 그 회원 글에 대한 신고의 보관본을 비운다. 관리자가 먼저 읽어 둔 신고를 저장하면
	// 옛 보관본으로 되살리지 않고 @Version 충돌로 거절되도록 버전을 올린다
	@Modifying(flushAutomatically = true)
	@Query("""
			update ReportJpaEntity r
			set r.snapshotTitle = null, r.snapshotBody = null, r.snapshotClearedAt = :clearedAt, r.version = r.version + 1
			where r.targetAuthorId = :targetAuthorId and r.snapshotClearedAt is null
			""")
	int clearSnapshotsOfAuthor(@Param("targetAuthorId") Long targetAuthorId, @Param("clearedAt") Instant clearedAt);

	// #649 만료 정리 전에 갱신할 신고를 신고 ID 오름차순으로 잠근다. 조건은 clearSnapshotsOfDecidedBefore와 같다.
	// 하드 삭제(lockUnclearedOfAuthor)와 같은 순서로 잠가야, 같은 작성자의 오래된 처리 신고 여러 건을 두 작업이
	// 서로 반대 순서로 잠가 교착되지 않는다 (PR #1101 리뷰)
	@Query(value = """
			select id from reports
			where status in ('RESOLVED', 'DISMISSED') and coalesce(processed_at, created_at) <= :cutoff
			  and (snapshot_cleared_at is null or reason_detail is not null)
			order by id
			for update
			""", nativeQuery = true)
	List<Long> lockDecidedBefore(@Param("cutoff") Instant cutoff);

	// #649 처리·기각한 지 1년 지난 신고의 보관본과 상세 사유를 지운다. 처리 시각이 없는 예전 처리 행은 접수 시각으로 본다.
	// 하드 삭제로 보관본만 먼저 비운 신고는 비운 시각을 그대로 두고 남은 상세 사유만 지운다. 이미 다 지운 신고는 다시 갱신하지 않는다.
	// 관리자가 먼저 읽어 둔 신고를 저장하면 @Version 충돌로 거절되도록 버전을 올린다
	@Modifying(flushAutomatically = true)
	@Query("""
			update ReportJpaEntity r
			set r.snapshotTitle = null, r.snapshotBody = null, r.reasonDetail = null,
			  r.snapshotClearedAt = coalesce(r.snapshotClearedAt, :clearedAt), r.version = r.version + 1
			where r.status in ('RESOLVED', 'DISMISSED') and coalesce(r.processedAt, r.createdAt) <= :cutoff
			  and (r.snapshotClearedAt is null or r.reasonDetail is not null)
			""")
	int clearSnapshotsOfDecidedBefore(@Param("cutoff") Instant cutoff, @Param("clearedAt") Instant clearedAt);

}
