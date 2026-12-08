package com.pawmento.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.stream.LongStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pawmento.report.application.port.out.FindReportPagePort;
import com.pawmento.report.application.port.out.FindReportPagePort.Criteria;
import com.pawmento.report.application.port.out.FindReportPagePort.Item;
import com.pawmento.support.PawmentoSpringTest;

// 운영 목록의 페이지는 신고 테이블만으로 정한다. 실제 PostgreSQL에서 상태 필터, id 내림차순, 커서, hasMore를 본다
@PawmentoSpringTest
class ReportPagePersistenceTest {

	private static final Instant BASE = Instant.parse("2026-11-01T00:00:00Z");

	@Autowired
	private FindReportPagePort findReportPagePort;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void clearReports() {
		jdbcTemplate.execute("TRUNCATE report_snapshot_attachment, reports RESTART IDENTITY");
	}

	@Test
	@DisplayName("#112-S10 상태별로 id 내림차순 커서 페이지를 돌려주고 없는 id 커서와 마지막 페이지의 hasMore를 지킨다")
	void pagesByStatusAndCursor() {
		LongStream.rangeClosed(1, 22).filter(id -> id != 11).forEach(id -> insert(id, "PENDING", false));
		insert(23, "RESOLVED", false);
		insert(24, "DISMISSED", false);

		var first = findReportPagePort.find(new Criteria("PENDING", 20, null));
		assertThat(first.items()).extracting(Item::reportId)
			.containsExactlyElementsOf(LongStream.iterate(22, id -> id - 1).filter(id -> id != 11).limit(20).boxed()
				.toList());
		assertThat(first.hasMore()).isTrue();
		assertThat(first.items()).first().isEqualTo(expected(22, "PENDING"));
		assertThat(first.items()).last().isEqualTo(expected(2, "PENDING"));

		var last = findReportPagePort.find(new Criteria("PENDING", 20, 2L));
		assertThat(last.items()).containsExactly(expected(1, "PENDING"));
		assertThat(last.hasMore()).isFalse();

		assertThat(findReportPagePort.find(new Criteria("PENDING", 3, 11L)).items()).extracting(Item::reportId)
			.containsExactly(10L, 9L, 8L);

		assertThat(findReportPagePort.find(new Criteria("RESOLVED", 20, null)).items())
			.containsExactly(expected(23, "RESOLVED"));
		assertThat(findReportPagePort.find(new Criteria("DISMISSED", 20, null)).items())
			.containsExactly(expected(24, "DISMISSED"));

		var empty = findReportPagePort.find(new Criteria("PENDING", 20, 1L));
		assertThat(empty.items()).isEmpty();
		assertThat(empty.hasMore()).isFalse();
	}

	@Test
	@DisplayName("#112-S12 스냅샷을 정리한 신고는 목록에 남고 제목은 null, snapshotExpired는 true다")
	void clearedSnapshotStaysInList() {
		insert(30, "DISMISSED", true);

		var page = findReportPagePort.find(new Criteria("DISMISSED", 20, null));

		assertThat(page.items()).extracting(Item::reportId, Item::snapshotTitle, Item::snapshotExpired)
			.containsExactly(tuple(30L, null, true));
	}

	private static Item expected(long id, String status) {
		return new Item(id, "POST", 100 + id, status, "SPAM", BASE.plusSeconds(id), "제목 " + id, false);
	}

	// 정리한 신고는 정리 작업처럼 제목·본문·설명을 비우고 snapshot_cleared_at을 채운다.
	// 신고자를 id마다 달리해 PENDING 고유 인덱스에 걸리지 않게 한다
	private void insert(long id, String status, boolean cleared) {
		jdbcTemplate.update("""
				INSERT INTO reports (id, target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  reason_detail, snapshot_title, snapshot_body, snapshot_category_code, snapshot_target_version,
				  snapshot_cleared_at, created_at, version, processed_by, processed_at, resolution_note)
				VALUES (?, 'POST', ?, 9, ?, ?, 'SPAM', NULL, ?, ?, 'LIFE', 0, ?, ?, 0, ?, ?, ?)
				""", id, 100 + id, 1000 + id, status, cleared ? null : "제목 " + id, cleared ? null : "본문 " + id,
				cleared ? Timestamp.from(BASE) : null, Timestamp.from(BASE.plusSeconds(id)),
				// 처리 완료·기각 행은 처리 필드 셋이 함께 있어야 한다(#92 ck_reports_processed_fields)
				processed(status) ? 1L : null, processed(status) ? Timestamp.from(BASE) : null,
				processed(status) ? "처리" : null);
		// 직접 넣은 id 뒤에서 IDENTITY가 시작하게 한다
		jdbcTemplate.queryForObject("SELECT setval(pg_get_serial_sequence('reports', 'id'), 1000)", Long.class);
	}

	private static boolean processed(String status) {
		return !"PENDING".equals(status);
	}

}
