package com.pawmento.report.application.service;

import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.exception.ReportNotFoundException;
import com.pawmento.report.application.port.in.GetReportDetailUseCase;
import com.pawmento.report.application.port.in.ListReportItemResult;
import com.pawmento.report.application.port.in.ListReportItemResult.ReasonType;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetState;
import com.pawmento.report.application.port.in.ReportDetailResult;
import com.pawmento.report.application.port.in.ReportStatus;
import com.pawmento.report.application.port.out.CheckReportAdminAccessPort;
import com.pawmento.report.application.port.out.FindReportDetailPort;
import com.pawmento.report.application.port.out.FindReportDetailPort.Detail;
import com.pawmento.report.application.port.out.FindSameTargetReportsPort;
import com.pawmento.report.application.port.out.FindTargetStatesPort;
import com.pawmento.report.application.port.out.LoadReportSnapshotAttachmentPort;
import com.pawmento.report.domain.TargetType;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GetReportDetailService implements GetReportDetailUseCase {

	private final CheckReportAdminAccessPort access;
	private final FindReportDetailPort reports;
	private final FindTargetStatesPort targetStates;
	private final LoadReportSnapshotAttachmentPort attachments;
	private final FindSameTargetReportsPort sameTarget;

	// 역할은 토큰이 아니라 지금 DB 값으로 다시 본다. 대상 행이 없어도 신고는 보여 주고 MISSING으로 표시한다(#92-S2)
	@Override
	@Transactional(readOnly = true)
	public ReportDetailResult get(Long memberId, Long reportId) {
		access.requireAdmin(memberId);
		var detail = reports.find(reportId).orElseThrow(ReportNotFoundException::new);
		var type = TargetType.valueOf(detail.targetType());
		var target = targetStates.find(type, Set.of(detail.targetId())).get(detail.targetId());
		var targetState = target == null ? TargetState.MISSING : TargetState.valueOf(target.state().name());
		// 한 건 더 읽어 50건을 넘는지 안다 (#1088-R2)
		var same = sameTarget.findPending(new FindSameTargetReportsPort.Target(detail.targetType(), detail.targetId()),
				detail.reportId(), ReportDetailResult.SAME_PENDING_LIMIT + 1).stream()
				.map(pending -> new ReportDetailResult.SamePending(pending.reportId(), pending.version(),
						ReasonType.valueOf(pending.reasonType()), pending.createdAt(),
						Objects.equals(pending.snapshotTargetVersion(), detail.snapshotTargetVersion()),
						pending.reporterId().equals(memberId)))
				.toList();
		return new ReportDetailResult(detail.reportId(),
				ListReportItemResult.TargetType.valueOf(type.name()),
				detail.targetId(), detail.reporterId(), detail.targetAuthorId(), ReportStatus.valueOf(detail.status()),
				ReasonType.valueOf(detail.reasonType()), detail.reasonDetail(), detail.createdAt(), detail.version(),
				detail.snapshotExpired(), snapshot(detail), targetState, target == null ? null : target.version(),
				detail.processedBy(), detail.processedAt(), detail.resolutionNote(), same.subList(0,
						Math.min(same.size(), ReportDetailResult.SAME_PENDING_LIMIT)),
				same.size() > ReportDetailResult.SAME_PENDING_LIMIT);
	}

	private ReportDetailResult.Snapshot snapshot(Detail detail) {
		if (detail.snapshotExpired()) {
			return null;
		}
		return new ReportDetailResult.Snapshot(detail.snapshotTitle(), detail.snapshotBody(),
				detail.snapshotCategoryCode(), detail.snapshotTargetVersion(),
				List.copyOf(attachments.findAssetIds(detail.reportId())));
	}

}
