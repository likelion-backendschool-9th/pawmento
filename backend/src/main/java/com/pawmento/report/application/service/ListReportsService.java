package com.pawmento.report.application.service;

import com.pawmento.report.application.port.in.ListReportItemResult;
import com.pawmento.report.application.port.in.ListReportItemResult.PostState;
import com.pawmento.report.application.port.in.ListReportItemResult.ReasonType;
import com.pawmento.report.application.port.in.ListReportsQuery;
import com.pawmento.report.application.port.in.ListReportsUseCase;
import com.pawmento.report.application.port.in.ReportStatus;
import com.pawmento.report.application.port.out.FindReportPagePort;
import com.pawmento.report.application.port.out.FindReportPagePort.Criteria;
import com.pawmento.report.application.port.out.FindReportPagePort.Item;

public class ListReportsService implements ListReportsUseCase {
	private final FindReportPagePort reports;

	public ListReportsService(FindReportPagePort reports) {
		this.reports = reports;
	}

	@Override
	public Page list(ListReportsQuery query) {
		var match = reports.find(new Criteria(query.status().name(), query.size(), query.beforeReportId()));
		var items = match.items();
		Long nextCursor = match.hasMore() ? items.getLast().reportId() : null;
		return new Page(items.stream().map(ListReportsService::toResult).toList(), nextCursor);
	}

	private static ListReportItemResult toResult(Item item) {
		return new ListReportItemResult(item.reportId(), item.postId(), ReportStatus.valueOf(item.status()),
				ReasonType.valueOf(item.reasonType()), item.createdAt(), item.snapshotTitle(),
				PostState.valueOf(item.postState()));
	}
}
