package com.pawmento.report.adapter.out.persistence;

import java.time.Instant;

import com.pawmento.report.application.port.out.FindMemberReportPagePort;
import com.pawmento.report.application.port.out.FindReportDetailPort;
import com.pawmento.report.application.port.out.FindReportPagePort;
import com.pawmento.report.domain.PreviousReport;
import com.pawmento.report.domain.Report;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 대상은 target_type+target_id로 가리키고 대상 테이블을 FK로 묶지 않는다. 부분 고유 인덱스는 db/report-schema.sql이 만든다
@Entity
@Table(name = "reports")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class ReportJpaEntity {

	// 같은 회원의 같은 대상 PENDING 신고는 하나다. 위반하면 DuplicateReportException으로 바꾼다
	static final String PENDING_UNIQUE_INDEX = "ux_reports_pending";

	static final String PENDING = "PENDING";
	static final String DISMISSED = "DISMISSED";

	// 스냅샷 상한은 글(Post)의 제목·본문 상한과 같다. report는 community 도메인을 import하지 않는다
	static final int SNAPSHOT_TITLE_MAX_LENGTH = 100;
	static final int SNAPSHOT_BODY_MAX_LENGTH = 5000;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false, length = 20)
	private String targetType;

	@Column(nullable = false, updatable = false)
	private Long targetId;

	// 관리자 상세의 authorId와 작성자 본인 처리 금지에 쓴다. 대상 행이 없어져도 남는다
	@Column(nullable = false, updatable = false)
	private Long targetAuthorId;

	// 탈퇴 회원의 하드 삭제를 막지 않도록 member를 FK로 참조하지 않는다
	@Column(nullable = false, updatable = false)
	private Long reporterId;

	// PENDING, RESOLVED, DISMISSED
	@Column(nullable = false, length = 20)
	private String status;

	@Column(nullable = false, updatable = false, length = 20)
	private String reasonType;

	// 입력한 설명을 저장한다. 설명이 비었거나 스냅샷 정리로 지웠으면 null이다
	@Column(length = Report.DETAIL_MAX_LENGTH)
	private String reasonDetail;

	// 제목이 없는 대상과 정리 작업 뒤에는 null이다
	@Column(length = SNAPSHOT_TITLE_MAX_LENGTH)
	private String snapshotTitle;

	@Column(length = SNAPSHOT_BODY_MAX_LENGTH)
	private String snapshotBody;

	// 글에만 있다
	@Column(updatable = false, length = 30)
	private String snapshotCategoryCode;

	// 기각 뒤 재신고 판정에 써서 정리하지 않는다
	@Column(nullable = false, updatable = false)
	private Long snapshotTargetVersion;

	// 정리 작업 전까지 늘 null이다
	private Instant snapshotClearedAt;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	// 처리·기각 단계가 쓴다
	@Version
	private Long version;

	static ReportJpaEntity pending(Report report, Instant now) {
		ReportJpaEntity entity = new ReportJpaEntity();
		entity.targetType = report.getTargetType().name();
		entity.targetId = report.getTargetId();
		entity.targetAuthorId = report.getTargetAuthorId();
		entity.reporterId = report.getReporterId();
		entity.status = PENDING;
		entity.reasonType = report.getReason().name();
		entity.reasonDetail = report.getReasonDetail();
		entity.snapshotTitle = report.getSnapshotTitle();
		entity.snapshotBody = report.getSnapshotBody();
		entity.snapshotCategoryCode = report.getSnapshotCategoryCode();
		entity.snapshotTargetVersion = report.getSnapshotTargetVersion();
		entity.createdAt = now;
		return entity;
	}

	FindReportPagePort.Item toPageItem() {
		return new FindReportPagePort.Item(id, targetType, targetId, status, reasonType, createdAt, snapshotTitle,
				snapshotClearedAt != null);
	}

	// 처리 시각 컬럼이 생기기 전까지 processedAt은 null이다 (#748 작업 순서)
	FindMemberReportPagePort.MemberItem toMemberReportItem() {
		return new FindMemberReportPagePort.MemberItem(id, reporterId, status, reasonType, targetType, createdAt, null);
	}

	FindReportDetailPort.Detail toDetail() {
		return new FindReportDetailPort.Detail(id, targetType, targetId, targetAuthorId, reporterId, status, reasonType,
				reasonDetail, createdAt, version, snapshotTitle, snapshotBody, snapshotCategoryCode,
				snapshotTargetVersion, snapshotClearedAt != null);
	}

	PreviousReport toPrevious() {
		return new PreviousReport(id, DISMISSED.equals(status), snapshotTargetVersion);
	}

}
