package com.pawmento.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Timestamp;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.DeletePostCommand;
import com.pawmento.community.application.port.in.DeletePostUseCase;
import com.pawmento.report.application.port.in.CreateReportCommand;
import com.pawmento.report.application.port.in.CreateReportUseCase;
import com.pawmento.report.application.port.in.ListReportItemResult;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetState;
import com.pawmento.report.application.port.in.ListReportsQuery;
import com.pawmento.report.application.port.in.ReportStatus;
import com.pawmento.report.application.port.in.ListReportsUseCase;

// 운영 목록이 신고 페이지에 community의 현재 글 상태를 붙이는지 실제 빈과 PostgreSQL로 본다.
// HTTP 경로와 관리자 보안은 #92에서 컨트롤러를 등록할 때 검증한다
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ReportListScenarioTest {

	private static final Long REPORTER = 1L;
	private static final Long AUTHOR = 2L;

	@Autowired
	private ListReportsUseCase listReportsUseCase;

	@Autowired
	private CreateReportUseCase createReportUseCase;

	@Autowired
	private CreatePostUseCase createPostUseCase;

	@Autowired
	private DeletePostUseCase deletePostUseCase;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void clearReports() {
		jdbcTemplate.execute("TRUNCATE report_snapshot_attachment, reports RESTART IDENTITY");
	}

	@Test
	@DisplayName("#112-S11 작성자가 지운 글의 신고는 목록에 남고 신고 당시 제목과 DELETED를, 지우지 않은 글은 VISIBLE을 보여 준다")
	void deletedPostReportStaysInList() {
		Long deletedPost = createPostUseCase.create(new CreatePostCommand(AUTHOR, "LIFE", "산책 후기", "공원 한 바퀴"));
		Long visiblePost = createPostUseCase.create(new CreatePostCommand(AUTHOR, "LIFE", "간식 추천", "닭가슴살"));
		Long deletedReport = report(deletedPost);
		Long visibleReport = report(visiblePost);
		deletePostUseCase.delete(new DeletePostCommand(AUTHOR, deletedPost));

		var page = listReportsUseCase.list(new ListReportsQuery(ReportStatus.PENDING, 20, null));

		assertThat(page.items())
			.extracting(ListReportItemResult::reportId, ListReportItemResult::targetId,
					ListReportItemResult::snapshotTitle, ListReportItemResult::targetState)
			.containsExactly(tuple(visibleReport, visiblePost, "간식 추천", TargetState.VISIBLE),
					tuple(deletedReport, deletedPost, "산책 후기", TargetState.DELETED));
	}

	@Test
	@DisplayName("#112-S15 대상 글 행이 없는 신고도 MISSING으로 남고 페이지 크기와 커서는 신고 id 기준 그대로다")
	void missingTargetKeepsPage() {
		Long firstPost = createPostUseCase.create(new CreatePostCommand(AUTHOR, "LIFE", "첫 글", "본문"));
		Long lastPost = createPostUseCase.create(new CreatePostCommand(AUTHOR, "LIFE", "마지막 글", "본문"));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM posts WHERE id = 900", Long.class)).isZero();
		insertPending(41, firstPost, "첫 글");
		insertPending(42, 900L, "사라진 글");
		insertPending(43, lastPost, "마지막 글");

		var first = listReportsUseCase.list(new ListReportsQuery(ReportStatus.PENDING, 2, null));

		assertThat(first.items())
			.extracting(ListReportItemResult::reportId, ListReportItemResult::snapshotTitle,
					ListReportItemResult::targetState)
			.containsExactly(tuple(43L, "마지막 글", TargetState.VISIBLE), tuple(42L, "사라진 글", TargetState.MISSING));
		assertThat(first.nextCursor()).isEqualTo(42L);

		var next = listReportsUseCase.list(new ListReportsQuery(ReportStatus.PENDING, 2, first.nextCursor()));

		assertThat(next.items()).extracting(ListReportItemResult::reportId, ListReportItemResult::targetState)
			.containsExactly(tuple(41L, TargetState.VISIBLE));
		assertThat(next.nextCursor()).isNull();
	}

	private Long report(Long postId) {
		return createReportUseCase.create(new CreateReportCommand(REPORTER, "POST", postId, "SPAM", null));
	}

	private void insertPending(long id, Long postId, String title) {
		jdbcTemplate.update("""
				INSERT INTO reports (id, target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  snapshot_title, snapshot_body, snapshot_category_code, snapshot_target_version, created_at, version)
				VALUES (?, 'POST', ?, ?, ?, 'PENDING', 'SPAM', ?, '본문', 'LIFE', 0, ?, 0)
				""", id, postId, AUTHOR, REPORTER, title, Timestamp.from(Instant.parse("2026-11-01T00:00:00Z")));
		// 직접 넣은 id 뒤에서 IDENTITY가 시작하게 한다
		jdbcTemplate.queryForObject("SELECT setval(pg_get_serial_sequence('reports', 'id'), 1000)", Long.class);
	}

}
