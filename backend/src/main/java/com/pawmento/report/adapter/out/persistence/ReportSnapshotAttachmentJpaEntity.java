package com.pawmento.report.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "report_snapshot_attachment",
		indexes = @Index(name = "idx_report_snapshot_attachment_asset", columnList = "asset_id"),
		uniqueConstraints = @UniqueConstraint(name = "uk_report_snapshot_attachment_order",
				columnNames = {"report_id", "sort_order"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class ReportSnapshotAttachmentJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "report_id", nullable = false, updatable = false)
	private ReportJpaEntity report;

	// media_assets에 FK를 두면 INSERT가 자산 행에 FOR KEY SHARE를 잡는다.
	// 작성자의 참조 해제가 이 잠금 때문에 신고 커밋을 기다릴 수 있으므로 asset id만 저장한다.
	@Column(nullable = false, updatable = false)
	private Long assetId;

	@Column(nullable = false, updatable = false)
	private int sortOrder;

	ReportSnapshotAttachmentJpaEntity(ReportJpaEntity report, Long assetId, int sortOrder) {
		this.report = report;
		this.assetId = assetId;
		this.sortOrder = sortOrder;
	}
}
