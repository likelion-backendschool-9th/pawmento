package com.pawmento.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.DeletePostCommand;
import com.pawmento.community.application.port.in.DeletePostUseCase;
import com.pawmento.community.application.port.in.EditPostCommand;
import com.pawmento.community.application.port.in.EditPostUseCase;
import com.pawmento.report.application.exception.DuplicateReportException;
import com.pawmento.report.application.port.in.CreateReportCommand;
import com.pawmento.report.application.port.in.CreateReportUseCase;
import com.pawmento.report.application.port.in.ListReportItemResult;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetState;
import com.pawmento.report.application.port.in.ListReportsQuery;
import com.pawmento.report.application.port.in.ListReportsUseCase;
import com.pawmento.report.application.port.in.ReportStatus;
import com.pawmento.report.application.port.out.LoadLatestReportPort;
import com.pawmento.report.application.port.out.LoadReportTargetPort;
import com.pawmento.report.domain.PreviousReport;
import com.pawmento.report.domain.ReportTarget;

// 접수가 읽기를 마친 직후에 다른 요청을 끼워 넣어 순서를 정한다. 끼어든 요청은 다른 스레드(별도 트랜잭션)에서 커밋까지 끝낸다.
// 실제 PostgreSQL에서 부분 고유 인덱스와 잠그지 않는 스냅샷 읽기를 확인한다. HTTP 변환(409 본문)은 ReportScenarioTest가 본다
@Import({ TestcontainersConfiguration.class, ReportConcurrentCreateTest.HookConfig.class })
// S13이 Clock을 고정하므로 파일 정리 작업을 끈다. 켜 두면 다른 테스트 컨텍스트가 같은 경로에 올린 파일을
// 이 컨텍스트 DB에 없는 오래된 파일로 보고 지울 수 있다(TestcontainersConfiguration 참고)
@SpringBootTest(properties = { "pawmento.media.worker.enabled=false", "pawmento.postcard.worker.enabled=false" })
class ReportConcurrentCreateTest {

	private static final Long AUTHOR = 2L;
	private static final Long REPORTER = 1L;

	// 글 작성·신고 캡처 시각. 끼어든 수정·삭제는 1초 뒤 시각으로 커밋한다
	private static final Instant CAPTURED_AT = Instant.parse("2026-11-29T01:00:00Z");

	@Autowired
	private Hooks hooks;

	@Autowired
	private TestClock clock;

	@Autowired
	private CreateReportUseCase createReportUseCase;

	@Autowired
	private ListReportsUseCase listReportsUseCase;

	@Autowired
	private CreatePostUseCase createPostUseCase;

	@Autowired
	private EditPostUseCase editPostUseCase;

	@Autowired
	private DeletePostUseCase deletePostUseCase;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#112-S5 [동시성] 같은 회원의 신고 두 개가 모두 중복 확인을 통과하면 하나만 접수되고 나머지는 409 예외다")
	void concurrentDuplicateReport() {
		Long postId = createPost();
		AtomicReference<Long> otherId = new AtomicReference<>();
		hooks.afterNextLatestLoad(() -> inOtherThread(() -> otherId.set(report(postId))));

		assertThatThrownBy(() -> report(postId)).isInstanceOf(DuplicateReportException.class)
			.hasMessage("이미 신고한 게시글이에요.")
			.hasCauseInstanceOf(DataIntegrityViolationException.class);

		assertThat(otherId.get()).isNotNull();
		assertThat(jdbcTemplate.queryForList("SELECT id FROM reports WHERE target_type = 'POST' AND target_id = ?"
				+ " AND reporter_id = ? AND status = 'PENDING'", Long.class, postId, REPORTER))
			.containsExactly(otherId.get());
	}

	@Test
	@DisplayName("#112-S13 [동시성] 글을 읽은 뒤 작성자의 수정이 먼저 커밋돼도 접수되고 처음 읽은 내용과 수정 전 시각이 스냅샷으로 남는다")
	void editCommittedAfterRead() {
		clock.set(CAPTURED_AT);
		Long postId = createPost();
		Long version = postVersion(postId);
		hooks.afterNextTargetLoad(() -> {
			clock.set(CAPTURED_AT.plusSeconds(1));
			inOtherThread(
					() -> editPostUseCase.edit(new EditPostCommand(AUTHOR, postId, "CARE", "수정한 글", "고친 본문")));
		});

		Long reportId = report(postId);

		assertThat(postVersion(postId)).isGreaterThan(version);
		assertOriginalSnapshot(reportId, version);
		assertCapturedBefore(reportId, postId, "updated_at");
		assertListedTargetState(reportId, TargetState.VISIBLE);
	}

	@Test
	@DisplayName("#112-S13 [동시성] 글을 읽은 뒤 작성자의 삭제가 먼저 커밋돼도 접수되고 처음 읽은 내용과 삭제 전 시각이 스냅샷으로 남는다")
	void deleteCommittedAfterRead() {
		clock.set(CAPTURED_AT);
		Long postId = createPost();
		Long version = postVersion(postId);
		hooks.afterNextTargetLoad(() -> {
			clock.set(CAPTURED_AT.plusSeconds(1));
			inOtherThread(() -> deletePostUseCase.delete(new DeletePostCommand(AUTHOR, postId)));
		});

		Long reportId = report(postId);

		assertThat(jdbcTemplate.queryForObject("SELECT deleted_at FROM posts WHERE id = ?", Object.class, postId))
			.isNotNull();
		assertOriginalSnapshot(reportId, version);
		assertCapturedBefore(reportId, postId, "deleted_at");
		assertListedTargetState(reportId, TargetState.DELETED);
	}

	// 목록의 현재 상태는 스냅샷이 아니라 끼어든 수정·삭제 뒤의 글을 따른다
	private void assertListedTargetState(Long reportId, TargetState expected) {
		var page = listReportsUseCase.list(new ListReportsQuery(ReportStatus.PENDING, 1, reportId + 1));
		assertThat(page.items()).extracting(ListReportItemResult::reportId, ListReportItemResult::snapshotTitle,
				ListReportItemResult::targetState)
			.containsExactly(tuple(reportId, "산책 후기", expected));
	}

	private void assertOriginalSnapshot(Long reportId, Long version) {
		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM reports WHERE id = ?", reportId);
		assertThat(row).containsEntry("status", "PENDING")
			.containsEntry("target_author_id", AUTHOR)
			.containsEntry("snapshot_title", "산책 후기")
			.containsEntry("snapshot_body", "공원 한 바퀴")
			.containsEntry("snapshot_category_code", "LIFE")
			.containsEntry("snapshot_target_version", version);
	}

	// created_at은 스냅샷 캡처 시각이다. 글을 만든 시각(CAPTURED_AT)과 같고, 1초 뒤 커밋된 수정·삭제보다 앞선다.
	// 시계를 고정하므로 같은 마이크로초나 시계 보정에 흔들리지 않는다
	private void assertCapturedBefore(Long reportId, Long postId, String postTimeColumn) {
		assertThat(jdbcTemplate.queryForObject("SELECT r.created_at = p.created_at AND r.created_at < p."
				+ postTimeColumn + " FROM reports r, posts p WHERE r.id = ? AND p.id = ?", Boolean.class, reportId,
				postId))
			.as("신고 created_at = 글 created_at < 글 %s", postTimeColumn)
			.isTrue();
	}

	private Long createPost() {
		return createPostUseCase.create(new CreatePostCommand(AUTHOR, "LIFE", "산책 후기", "공원 한 바퀴"));
	}

	private Long report(Long postId) {
		return createReportUseCase.create(new CreateReportCommand(REPORTER, "POST", postId, "SPAM", null));
	}

	private Long postVersion(Long postId) {
		return jdbcTemplate.queryForObject("SELECT version FROM posts WHERE id = ?", Long.class, postId);
	}

	// 다른 요청처럼 별도 스레드(별도 트랜잭션)에서 실행하고 커밋이 끝날 때까지 기다린다
	private static void inOtherThread(Runnable request) {
		AtomicReference<Throwable> error = new AtomicReference<>();
		Thread thread = new Thread(() -> {
			try {
				request.run();
			}
			catch (Throwable e) {
				error.set(e);
			}
		}, "other-request");
		thread.start();
		try {
			thread.join(10_000);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
		assertThat(thread.isAlive()).as("끼어든 요청이 10초 안에 끝나야 한다").isFalse();
		assertThat(error.get()).as("끼어든 요청은 성공해야 한다").isNull();
	}

	@TestConfiguration
	static class HookConfig {

		@Bean
		Hooks hooks() {
			return new Hooks();
		}

		@Bean
		@Primary
		TestClock testClock() {
			return new TestClock();
		}

		@Bean
		@Primary
		LoadReportTargetPort hookedLoadReportTargetPort(
				@Qualifier("postReportTargetAdapter") LoadReportTargetPort delegate, Hooks hooks) {
			return (type, targetId) -> {
				Optional<ReportTarget> found = delegate.load(type, targetId);
				hooks.runAfterTargetLoad();
				return found;
			};
		}

		@Bean
		@Primary
		LoadLatestReportPort hookedLoadLatestReportPort(
				@Qualifier("reportPersistenceAdapter") LoadLatestReportPort delegate, Hooks hooks) {
			return (targetType, targetId, reporterId) -> {
				Optional<PreviousReport> found = delegate.findLatest(targetType, targetId, reporterId);
				hooks.runAfterLatestLoad();
				return found;
			};
		}

	}

	// 테스트가 정한 시각을 돌려준다. 끼어든 요청의 스레드도 같은 값을 본다
	static final class TestClock extends Clock {

		private final AtomicReference<Instant> now;
		private final ZoneId zone;

		TestClock() {
			this(new AtomicReference<>(CAPTURED_AT), ZoneId.of("Asia/Seoul"));
		}

		private TestClock(AtomicReference<Instant> now, ZoneId zone) {
			this.now = now;
			this.zone = zone;
		}

		void set(Instant instant) {
			now.set(instant);
		}

		@Override
		public ZoneId getZone() {
			return zone;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return new TestClock(now, zone);
		}

		@Override
		public Instant instant() {
			return now.get();
		}

	}

	// 다음 한 번의 읽기 직후에 정해 둔 작업을 끼워 넣는다. 끼어든 요청 안의 읽기에는 다시 끼어들지 않는다
	static final class Hooks {

		private final AtomicReference<Runnable> afterTargetLoad = new AtomicReference<>();
		private final AtomicReference<Runnable> afterLatestLoad = new AtomicReference<>();

		void afterNextTargetLoad(Runnable action) {
			afterTargetLoad.set(action);
		}

		void afterNextLatestLoad(Runnable action) {
			afterLatestLoad.set(action);
		}

		void runAfterTargetLoad() {
			run(afterTargetLoad);
		}

		void runAfterLatestLoad() {
			run(afterLatestLoad);
		}

		private static void run(AtomicReference<Runnable> slot) {
			Runnable action = slot.getAndSet(null);
			if (action != null) {
				action.run();
			}
		}

	}

}
