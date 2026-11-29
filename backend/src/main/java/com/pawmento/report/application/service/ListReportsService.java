package com.pawmento.report.application.service;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toSet;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.port.in.ListReportItemResult;
import com.pawmento.report.application.port.in.ListReportItemResult.ReasonType;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetState;
import com.pawmento.report.application.port.in.ListReportsQuery;
import com.pawmento.report.application.port.in.ListReportsUseCase;
import com.pawmento.report.application.port.in.ReportStatus;
import com.pawmento.report.application.port.out.FindReportPagePort;
import com.pawmento.report.application.port.out.FindReportPagePort.Criteria;
import com.pawmento.report.application.port.out.FindReportPagePort.Item;
import com.pawmento.report.application.port.out.FindTargetStatesPort;
import com.pawmento.report.domain.TargetType;

@Service
public class ListReportsService implements ListReportsUseCase {
	private final FindReportPagePort reports;
	private final FindTargetStatesPort targetStates;

	public ListReportsService(FindReportPagePort reports, FindTargetStatesPort targetStates) {
		this.reports = reports;
		this.targetStates = targetStates;
	}

	// 페이지와 커서는 신고 id로만 정한다. 대상 상태 조회 결과가 빠져도 항목은 MISSING으로 남는다
	@Override
	@Transactional(readOnly = true)
	public Page list(ListReportsQuery query) {
		var match = reports.find(new Criteria(query.status().name(), query.size(), query.beforeReportId()));
		var items = match.items();
		var states = findStates(items);
		Long nextCursor = match.hasMore() ? items.getLast().reportId() : null;
		return new Page(items.stream().map(item -> toResult(item, states)).toList(), nextCursor);
	}

	private Map<TargetType, Map<Long, FindTargetStatesPort.TargetState>> findStates(List<Item> items) {
		var idsByType = items.stream()
			.collect(groupingBy(item -> TargetType.valueOf(item.targetType()), mapping(Item::targetId, toSet())));
		var states = new HashMap<TargetType, Map<Long, FindTargetStatesPort.TargetState>>();
		idsByType.forEach((type, ids) -> states.put(type, targetStates.find(type, ids)));
		return states;
	}

	private static ListReportItemResult toResult(Item item,
			Map<TargetType, Map<Long, FindTargetStatesPort.TargetState>> states) {
		var found = states.get(TargetType.valueOf(item.targetType())).get(item.targetId());
		var targetState = found == null ? TargetState.MISSING : TargetState.valueOf(found.name());
		return new ListReportItemResult(item.reportId(), ListReportItemResult.TargetType.valueOf(item.targetType()),
				item.targetId(), ReportStatus.valueOf(item.status()), ReasonType.valueOf(item.reasonType()),
				item.createdAt(), item.snapshotTitle(), targetState, item.snapshotExpired());
	}
}
