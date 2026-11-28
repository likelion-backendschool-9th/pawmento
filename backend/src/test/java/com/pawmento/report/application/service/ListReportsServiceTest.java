package com.pawmento.report.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.LongStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.report.application.port.in.ListReportItemResult;
import com.pawmento.report.application.port.in.ListReportItemResult.ReasonType;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetState;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetType;
import com.pawmento.report.application.port.in.ListReportsQuery;
import com.pawmento.report.application.port.in.ReportStatus;
import com.pawmento.report.application.port.out.FindReportPagePort;
import com.pawmento.report.application.port.out.FindReportPagePort.Criteria;
import com.pawmento.report.application.port.out.FindReportPagePort.Item;
import com.pawmento.report.application.port.out.FindReportPagePort.Match;
import com.pawmento.report.application.port.out.FindTargetStatesPort;

class ListReportsServiceTest {
	private final FindReportPagePort reports = mock(FindReportPagePort.class);
	private final FindTargetStatesPort targetStates = mock(FindTargetStatesPort.class);
	private final ListReportsService service = new ListReportsService(reports, targetStates);

	@Test
	@DisplayName("#92-S1 다음 페이지가 있을 때만 마지막으로 반환한 신고 ID를 다음 커서로 쓴다")
	void derivesCursorFromLastReturnedReport() {
		var query = new ListReportsQuery(ReportStatus.PENDING, 20, null);
		var firstItems = LongStream.iterate(21, id -> id - 1).limit(20)
				.mapToObj(ListReportsServiceTest::pendingReport).toList();
		when(reports.find(new Criteria("PENDING", 20, null))).thenReturn(new Match(firstItems, true));
		when(reports.find(new Criteria("PENDING", 20, 2L)))
				.thenReturn(new Match(List.of(pendingReport(1)), false));
		when(targetStates.find(com.pawmento.report.domain.TargetType.POST, Set.of(201L)))
				.thenReturn(Map.of(201L, FindTargetStatesPort.TargetState.VISIBLE));

		var first = service.list(query);
		assertThat(first.items()).extracting(ListReportItemResult::reportId)
				.containsExactlyElementsOf(firstItems.stream().map(Item::reportId).toList());
		assertThat(first.items().getFirst()).isEqualTo(new ListReportItemResult(21L, TargetType.POST, 201L,
				ReportStatus.PENDING, ReasonType.PRIVACY, Instant.EPOCH, "신고 당시 제목", TargetState.VISIBLE, false));
		assertThat(first.nextCursor()).isEqualTo(2L);

		var last = service.list(new ListReportsQuery(ReportStatus.PENDING, 20, first.nextCursor()));
		assertThat(last.items()).extracting(ListReportItemResult::reportId).containsExactly(1L);
		assertThat(last.nextCursor()).isNull();
	}

	@Test
	@DisplayName("#92-S1 선택한 상태와 커서에 해당하는 신고가 없으면 빈 페이지로 끝낸다")
	void endsOnEmptyResult() {
		var query = new ListReportsQuery(ReportStatus.DISMISSED, 50, 15L);
		when(reports.find(new Criteria("DISMISSED", 50, 15L))).thenReturn(new Match(List.of(), false));

		var page = service.list(query);
		assertThat(page.items()).isEmpty();
		assertThat(page.nextCursor()).isNull();
	}

	@Test
	@DisplayName("#92-S1 지원하지 않는 저장소 코드는 정상 목록 값으로 대체하지 않는다")
	void rejectsUnknownStoredCode() {
		var criteria = new Criteria("PENDING", 20, null);
		var item = new Item(21L, "POST", 201L, "PENDING", "UNKNOWN", Instant.EPOCH, "신고 당시 제목", false);
		when(reports.find(criteria)).thenReturn(new Match(List.of(item), false));

		assertThatThrownBy(() -> service.list(new ListReportsQuery(ReportStatus.PENDING, 20, null)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("#112-S15 대상 조회에서 빠진 대상은 MISSING으로 남기고 페이지 크기와 커서는 신고 id로 정한다")
	void marksMissingTargetsWithoutChangingPage() {
		var criteria = new Criteria("PENDING", 2, null);
		var items = List.of(
				new Item(43L, "POST", 7L, "PENDING", "SPAM", Instant.EPOCH, "남은 글", false),
				new Item(42L, "POST", 900L, "PENDING", "SPAM", Instant.EPOCH, "없는 글", true));
		when(reports.find(criteria)).thenReturn(new Match(items, true));
		when(targetStates.find(com.pawmento.report.domain.TargetType.POST, Set.of(7L, 900L)))
				.thenReturn(Map.of(7L, FindTargetStatesPort.TargetState.DELETED));

		var page = service.list(new ListReportsQuery(ReportStatus.PENDING, 2, null));
		assertThat(page.items()).extracting(ListReportItemResult::reportId, ListReportItemResult::targetState,
				ListReportItemResult::snapshotTitle, ListReportItemResult::snapshotExpired)
				.containsExactly(tuple(43L, TargetState.DELETED, "남은 글", false),
						tuple(42L, TargetState.MISSING, "없는 글", true));
		assertThat(page.nextCursor()).isEqualTo(42L);
	}

	private static Item pendingReport(long id) {
		return new Item(id, "POST", 201L, "PENDING", "PRIVACY", Instant.EPOCH, "신고 당시 제목", false);
	}
}
