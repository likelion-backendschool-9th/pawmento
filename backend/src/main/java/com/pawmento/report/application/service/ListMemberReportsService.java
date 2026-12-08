package com.pawmento.report.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.port.in.ListMemberReportsQuery;
import com.pawmento.report.application.port.in.ListMemberReportsUseCase;
import com.pawmento.report.application.port.in.ListReportItemResult.ReasonType;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetType;
import com.pawmento.report.application.port.in.MemberReportItemResult;
import com.pawmento.report.application.port.in.MemberReportItemResult.Relation;
import com.pawmento.report.application.port.in.ReportStatus;
import com.pawmento.report.application.port.out.CheckReportAdminAccessPort;
import com.pawmento.report.application.port.out.FindMemberReportPagePort;
import com.pawmento.report.application.port.out.FindMemberReportPagePort.MemberCriteria;
import com.pawmento.report.application.port.out.FindMemberReportPagePort.MemberItem;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ListMemberReportsService implements ListMemberReportsUseCase {
	private final CheckReportAdminAccessPort access;
	private final FindMemberReportPagePort reports;

	// 역할은 지금 DB 값으로 다시 본다. 회원이 지금 있는지 member에 묻지 않고 신고 행의 회원 ID로만 거른다(#748 정한 것)
	@Override
	@Transactional(readOnly = true)
	public Page list(ListMemberReportsQuery query) {
		access.requireAdmin(query.adminId());
		var match = reports.findOfMember(new MemberCriteria(query.memberId(), query.size(), query.beforeReportId()));
		var items = match.items();
		Long nextCursor = match.hasMore() ? items.getLast().reportId() : null;
		return new Page(items.stream().map(item -> toResult(item, query.memberId())).toList(), nextCursor);
	}

	private static MemberReportItemResult toResult(MemberItem item, Long memberId) {
		var relation = item.reporterId().equals(memberId) ? Relation.REPORTER : Relation.TARGET_AUTHOR;
		return new MemberReportItemResult(item.reportId(), relation, ReportStatus.valueOf(item.status()),
				ReasonType.valueOf(item.reasonType()), TargetType.valueOf(item.targetType()), item.createdAt(),
				item.processedAt());
	}
}
