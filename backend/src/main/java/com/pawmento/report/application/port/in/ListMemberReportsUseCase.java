package com.pawmento.report.application.port.in;

import java.util.List;

public interface ListMemberReportsUseCase {
	Page list(ListMemberReportsQuery query);

	record Page(List<MemberReportItemResult> items, Long nextCursor) {
		public Page {
			items = List.copyOf(items);
		}
	}
}
