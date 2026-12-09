package com.pawmento.report.application.service;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toSet;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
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
import com.pawmento.report.application.port.out.FindSameTargetReportsPort;
import com.pawmento.report.application.port.out.FindTargetStatesPort;
import com.pawmento.report.domain.TargetType;

@Service
public class ListReportsService implements ListReportsUseCase {
	private final FindReportPagePort reports;
	private final FindTargetStatesPort targetStates;
	private final FindSameTargetReportsPort sameTarget;

	public ListReportsService(FindReportPagePort reports, FindTargetStatesPort targetStates,
			FindSameTargetReportsPort sameTarget) {
		this.reports = reports;
		this.targetStates = targetStates;
		this.sameTarget = sameTarget;
	}

	// 페이지와 커서는 신고 id로만 정한다. 대상 상태 조회 결과가 빠져도 항목은 MISSING으로 남는다.
	// 목록과 대기 신고 수를 한 스냅샷에서 읽는다. READ COMMITTED면 그 사이 처리된 신고 때문에 PENDING 항목의 수가
	// 0이 될 수 있다(#1088-R1 자신 포함, PR #1101 리뷰)
	@Override
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Page list(ListReportsQuery query) {
		var match = reports.find(new Criteria(query.status().name(), query.size(), query.beforeReportId()));
		var items = match.items();
		var states = findStates(items);
		// 한 페이지의 대상을 모아 한 번에 센다 (#1088-R1)
		var pending = items.isEmpty() ? Map.<FindSameTargetReportsPort.Target, Long>of()
				: sameTarget.countPending(items.stream().map(item -> new FindSameTargetReportsPort.Target(item.targetType(),
						item.targetId())).distinct().toList());
		Long nextCursor = match.hasMore() ? items.getLast().reportId() : null;
		return new Page(items.stream().map(item -> toResult(item, states, pending.getOrDefault(
				new FindSameTargetReportsPort.Target(item.targetType(), item.targetId()), 0L))).toList(), nextCursor);
	}

	private Map<TargetType, Map<Long, FindTargetStatesPort.Target>> findStates(List<Item> items) {
		var idsByType = items.stream()
			.collect(groupingBy(item -> TargetType.valueOf(item.targetType()), mapping(Item::targetId, toSet())));
		var states = new HashMap<TargetType, Map<Long, FindTargetStatesPort.Target>>();
		idsByType.forEach((type, ids) -> states.put(type, targetStates.find(type, ids)));
		return states;
	}

	private static ListReportItemResult toResult(Item item,
			Map<TargetType, Map<Long, FindTargetStatesPort.Target>> states, long targetPendingCount) {
		var found = states.get(TargetType.valueOf(item.targetType())).get(item.targetId());
		var targetState = found == null ? TargetState.MISSING : TargetState.valueOf(found.state().name());
		return new ListReportItemResult(item.reportId(), ListReportItemResult.TargetType.valueOf(item.targetType()),
				item.targetId(), ReportStatus.valueOf(item.status()), ReasonType.valueOf(item.reasonType()),
				item.createdAt(), item.snapshotTitle(), targetState, item.snapshotExpired(), targetPendingCount);
	}
}
