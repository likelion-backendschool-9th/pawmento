package com.pawmento.report.adapter.out.persistence;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.exception.DuplicateReportException;
import com.pawmento.report.application.port.out.ClearReportSnapshotsPort;
import com.pawmento.report.application.port.out.CountReportsByStatusPort;
import com.pawmento.report.application.port.out.DecideReportPort;
import com.pawmento.report.application.port.out.FindMemberReportPagePort;
import com.pawmento.report.application.port.out.FindReportDetailPort;
import com.pawmento.report.application.port.out.FindReportPagePort;
import com.pawmento.report.application.port.out.FindSameTargetReportsPort;
import com.pawmento.report.application.port.out.LoadLatestReportPort;
import com.pawmento.report.application.port.out.LoadReportSnapshotAttachmentPort;
import com.pawmento.report.application.port.out.SaveReportPort;
import com.pawmento.report.domain.PreviousReport;
import com.pawmento.report.domain.Report;
import com.pawmento.report.domain.TargetType;

import lombok.RequiredArgsConstructor;

// 신고와 스냅샷 이미지의 저장을 맡는다
@Component
@RequiredArgsConstructor
class ReportPersistenceAdapter implements SaveReportPort, LoadLatestReportPort, FindReportPagePort,
		LoadReportSnapshotAttachmentPort, ClearReportSnapshotsPort, CountReportsByStatusPort, FindReportDetailPort,
		FindMemberReportPagePort, DecideReportPort, FindSameTargetReportsPort {

	private final ReportJpaRepository reportJpaRepository;
	private final ReportSnapshotAttachmentJpaRepository snapshotAttachments;

	@Value("${pawmento.report.snapshot-images.enabled:true}")
	private boolean snapshotImagesEnabled;

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Long save(Report report, Instant capturedAt) {
		try {
			// flush해야 부분 고유 인덱스 위반이 커밋 때가 아니라 여기서 난다
			// DB는 마이크로초까지 저장한다
			var saved = reportJpaRepository
				.saveAndFlush(ReportJpaEntity.pending(report, capturedAt.truncatedTo(ChronoUnit.MICROS)));
			List<Long> attachmentIds = report.getSnapshotAttachmentIds();
			if (snapshotImagesEnabled && !attachmentIds.isEmpty()) {
				snapshotAttachments.saveAll(IntStream.range(0, attachmentIds.size())
					.mapToObj(order -> new ReportSnapshotAttachmentJpaEntity(saved, attachmentIds.get(order), order))
					.toList());
			}
			return saved.getId();
		}
		catch (DataIntegrityViolationException e) {
			// 중복 확인 뒤 같은 회원의 같은 대상 신고가 먼저 저장됐다. 같은 버전 신고가 기각된 뒤 재신고가 겹친 경우도 같다(#92-S6).
			// 다른 제약 위반은 그대로 올린다
			if (isViolation(e, ReportJpaEntity.PENDING_UNIQUE_INDEX)
					|| isViolation(e, ReportJpaEntity.VERSION_UNIQUE_INDEX)) {
				throw new DuplicateReportException(e);
			}
			throw e;
		}
	}

	@Override
	public boolean existsByAssetId(Long assetId) {
		return snapshotAttachments.existsByAssetId(assetId);
	}

	@Override
	public List<Long> findAssetIds(Long reportId) {
		return snapshotAttachments.findAssetIdsOf(reportId);
	}

	@Override
	public boolean existsInSnapshot(Long reportId, Long assetId) {
		return snapshotAttachments.existsInLiveSnapshot(reportId, assetId);
	}

	@Override
	public Optional<PreviousReport> findLatest(TargetType targetType, Long targetId, Long reporterId) {
		return reportJpaRepository
			.findFirstByTargetTypeAndTargetIdAndReporterIdOrderByIdDesc(targetType.name(), targetId, reporterId)
			.map(ReportJpaEntity::toPrevious);
	}

	// size + 1건을 읽어 다음 페이지가 있는지 정하고 size건만 돌려준다
	@Override
	public Match find(Criteria criteria) {
		Limit limit = Limit.of(criteria.size() + 1);
		List<ReportJpaEntity> found = criteria.beforeReportId() == null
				? reportJpaRepository.findByStatusOrderByIdDesc(criteria.status(), limit)
				: reportJpaRepository.findByStatusAndIdLessThanOrderByIdDesc(criteria.status(),
						criteria.beforeReportId(), limit);
		boolean hasMore = found.size() > criteria.size();
		List<Item> items = found.stream().limit(criteria.size()).map(ReportJpaEntity::toPageItem).toList();
		return new Match(items, hasMore);
	}

	@Override
	public MemberMatch findOfMember(MemberCriteria criteria) {
		Limit limit = Limit.of(criteria.size() + 1);
		List<ReportJpaEntity> found = criteria.beforeReportId() == null
				? reportJpaRepository.findOfMember(criteria.memberId(), limit)
				: reportJpaRepository.findOfMemberBefore(criteria.memberId(), criteria.beforeReportId(), limit);
		boolean hasMore = found.size() > criteria.size();
		var items = found.stream().limit(criteria.size()).map(ReportJpaEntity::toMemberReportItem).toList();
		return new MemberMatch(items, hasMore);
	}

	@Override
	public boolean decide(Long reportId, Long expectedVersion, String status, Long processedBy, Instant processedAt,
			String resolutionNote) {
		return reportJpaRepository.decide(reportId, expectedVersion, status, processedBy, processedAt,
				resolutionNote) == 1;
	}

	@Override
	public Optional<Detail> find(Long reportId) {
		return reportJpaRepository.findById(reportId).map(ReportJpaEntity::toDetail);
	}

	@Override
	public Map<String, Long> countByStatus() {
		return reportJpaRepository.countByStatus().stream()
				.collect(Collectors.toMap(ReportJpaRepository.StatusCount::getStatus,
						ReportJpaRepository.StatusCount::getReportCount));
	}

	@Override
	public Map<Target, Long> countPending(Collection<Target> targets) {
		Map<Target, Long> counts = new HashMap<>();
		targets.stream().collect(Collectors.groupingBy(Target::type, Collectors.mapping(Target::id, Collectors.toSet())))
				.forEach((type, ids) -> reportJpaRepository.countPendingOfTargets(type, ids).forEach(
						count -> counts.put(new Target(count.getTargetType(), count.getTargetId()), count.getReportCount())));
		return counts;
	}

	@Override
	public List<Pending> findPending(Target target, Long excludeReportId, int limit) {
		return reportJpaRepository.findPendingOfTarget(target.type(), target.id(), excludeReportId, Limit.of(limit))
				.stream().map(ReportJpaEntity::toPending).toList();
	}

	@Override
	public List<Pending> findAll(Collection<Long> reportIds) {
		return reportJpaRepository.findAllById(reportIds).stream().map(ReportJpaEntity::toPending).toList();
	}

	private static boolean isViolation(DataIntegrityViolationException e, String constraintName) {
		return e.getCause() instanceof ConstraintViolationException violation
				&& constraintName.equalsIgnoreCase(violation.getConstraintName());
	}

	@Override
	public void clearOfAuthor(Long targetAuthorId, Instant clearedAt) {
		// 신고 ID 오름차순으로 먼저 잠근다. 같은 순서로 잠그는 묶어 처리(#1088-R3)와 교착되지 않는다
		reportJpaRepository.lockUnclearedOfAuthor(targetAuthorId);
		reportJpaRepository.clearSnapshotsOfAuthor(targetAuthorId, clearedAt);
		snapshotAttachments.deleteSnapshotsOfAuthor(targetAuthorId);
	}

	// 회원 하드 삭제(clearOfAuthor)와 같이 신고 행을 ID 오름차순으로 먼저 잠그고 갱신한 뒤 이미지 참조를 지운다. 순서가 다르면 같은 신고를
	// 동시에 비울 때 서로 상대가 잡은 행을 기다려 교착된다. 이미지 참조 조건은 상태·처리 시각만 보므로 갱신 뒤에도 대상이 같다.
	// 참조가 없어진 파일은 media 정리가 회수한다
	@Override
	public int clearDecidedBefore(Instant cutoff, Instant clearedAt) {
		reportJpaRepository.lockDecidedBefore(cutoff);
		int cleared = reportJpaRepository.clearSnapshotsOfDecidedBefore(cutoff, clearedAt);
		snapshotAttachments.deleteSnapshotsOfDecidedBefore(cutoff);
		return cleared;
	}

}
