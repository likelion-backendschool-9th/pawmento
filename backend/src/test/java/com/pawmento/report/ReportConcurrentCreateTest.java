package com.pawmento.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.TestcontainersConfiguration;
import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.DeletePostCommand;
import com.pawmento.community.application.port.in.DeletePostUseCase;
import com.pawmento.community.application.port.in.EditPostCommand;
import com.pawmento.community.application.port.in.EditPostUseCase;
import com.pawmento.media.application.port.in.ProcessMediaWorkUseCase;
import com.pawmento.media.application.port.out.DeleteMediaFilesPort;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.MediaUploadStatus;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.report.application.exception.DuplicateReportException;
import com.pawmento.report.application.port.in.CreateReportCommand;
import com.pawmento.report.application.port.in.CreateReportUseCase;
import com.pawmento.report.application.port.in.ListReportItemResult;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetState;
import com.pawmento.report.application.port.in.ListReportsQuery;
import com.pawmento.report.application.port.in.ListReportsUseCase;
import com.pawmento.report.application.port.in.ReportStatus;
import com.pawmento.report.application.port.out.HoldReportTargetAuthorPort;
import com.pawmento.report.application.port.out.LoadLatestReportPort;
import com.pawmento.report.application.port.out.LoadReportTargetPort;
import com.pawmento.report.application.port.out.SaveReportPort;
import com.pawmento.report.domain.PreviousReport;
import com.pawmento.report.domain.ReportTarget;
import com.pawmento.report.domain.TargetType;

// 훅과 별도 스레드로 신고·작성자·삭제 작업의 트랜잭션 순서를 정한다. 부분 고유 인덱스와 권고 잠금은 실제 PostgreSQL로 확인한다.
// 시계를 고정하므로 파일 정리 작업을 끈다. 실파일을 다루는 시나리오는 별도 임시 미디어 경로를 쓴다(TestcontainersConfiguration 참고).
@Import({ TestcontainersConfiguration.class, ReportConcurrentCreateTest.HookConfig.class })
@SpringBootTest(properties = { "pawmento.media.worker.enabled=false", "pawmento.postcard.worker.enabled=false",
		"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij" })
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ReportConcurrentCreateTest {

	private static final Long AUTHOR = 2L;
	private static final Long REPORTER = 1L;

	// 글 작성·신고 캡처 시각. 끼어든 수정·삭제는 1초 뒤 시각으로 커밋한다
	private static final Instant CAPTURED_AT = Instant.parse("2026-11-29T01:00:00Z");

	@TempDir
	static Path storage;

	@DynamicPropertySource
	static void storageProperties(DynamicPropertyRegistry registry) {
		registry.add("pawmento.media.root", storage::toString);
	}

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

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private LoadMediaAssetPort loadAssets;

	@Autowired
	private SaveMediaAssetPort saveAssets;

	@Autowired
	private ProcessMediaWorkUseCase worker;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@BeforeEach
	void resetClock() {
		clock.set(CAPTURED_AT);
	}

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

	@Test
	@DisplayName("#498-S6 [동시성] 신고가 읽은 뒤 작성자가 이미지를 빼면 삭제 작업을 미뤘다가 파일을 보존한다")
	void editDefersDeletionUntilReportCommits(CapturedOutput output) throws Exception {
		var post = createPostWithImages();
		hooks.afterNextTargetLoad(() -> {
			clock.set(CAPTURED_AT.plusSeconds(1));
			inOtherThread(() -> removeFirstImage(post));
			assertThat(postVersion(post.id())).isGreaterThan(post.version());
			assertDeferredDeletion(post.first());
		});

		Long reportId = reportViaHttp(post.id());

		assertOriginalSnapshot(reportId, post.version());
		assertSnapshotImages(reportId, post.first().id(), post.second().id());
		assertThat(output.getAll()).doesNotContain("Media work failed:");
		clock.set(clock.instant().plusSeconds(5));
		assertThat(worker.processNext()).isTrue();
		assertRetained(post.first());
	}

	@Test
	@DisplayName("#498-S6 [동시성] 신고가 읽은 뒤 작성자가 글을 지우면 삭제 작업을 미뤘다가 두 파일을 보존한다")
	void deleteDefersDeletionUntilReportCommits(CapturedOutput output) throws Exception {
		var post = createPostWithImages();
		hooks.afterNextTargetLoad(() -> {
			clock.set(CAPTURED_AT.plusSeconds(1));
			inOtherThread(() -> deletePostUseCase.delete(new DeletePostCommand(AUTHOR, post.id())));
			assertThat(jdbcTemplate.queryForObject("SELECT deleted_at FROM posts WHERE id = ?", Object.class, post.id()))
				.isNotNull();
			assertDeferredDeletion(post.first(), post.second());
		});

		Long reportId = reportViaHttp(post.id());

		assertOriginalSnapshot(reportId, post.version());
		assertSnapshotImages(reportId, post.first().id(), post.second().id());
		assertThat(output.getAll()).doesNotContain("Media work failed:");
		clock.set(clock.instant().plusSeconds(5));
		assertThat(worker.processNext()).isTrue();
		assertThat(worker.processNext()).isTrue();
		assertRetained(post.first());
		assertRetained(post.second());
		assertListedTargetState(reportId, TargetState.DELETED);
	}

	@Test
	@DisplayName("#498-S7 [장애] 신고 저장이 롤백되면 미뤘던 작업이 이미지 파일을 지우고 신고 행도 남지 않는다")
	void failedSaveReleasesImageProtection() throws Exception {
		var post = createPostWithImages();
		hooks.afterNextTargetLoad(() -> {
			inOtherThread(() -> removeFirstImage(post));
			assertDeferredDeletion(post.first());
		});
		var failure = new IllegalStateException("신고 저장 실패(테스트)");
		hooks.afterSave.set(() -> {
			throw failure;
		});

		assertThatThrownBy(() -> report(post.id())).isSameAs(failure);

		clock.set(clock.instant().plusSeconds(5));
		assertThat(worker.processNext()).isTrue();
		assertRemoved(post.first());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM reports WHERE target_id = ?", Long.class, post.id()))
			.isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM report_snapshot_attachment WHERE asset_id IN (?, ?)",
			Long.class, post.first().id(), post.second().id())).isZero();
	}

	@Test
	@DisplayName("#498-S8 [동시성] 작성자가 커밋하기 전 신고가 이전 판으로 접수되고 삭제 작업은 파일을 보존한다")
	void reportDoesNotWaitForAuthorCommit() throws Exception {
		var post = createPostWithImages();
		var beforeAuthorCommit = new Pause();
		var author = startOtherThread("post-author", () -> transactionTemplate.executeWithoutResult(status -> {
			removeFirstImage(post);
			beforeAuthorCommit.stop();
		}));
		var reportId = new AtomicReference<Long>();
		try {
			beforeAuthorCommit.awaitStopped();
			inOtherThread(() -> reportId.set(reportViaHttp(post.id())));
			assertThat(postVersion(post.id())).isEqualTo(post.version());
		} finally {
			beforeAuthorCommit.resume();
			author.awaitCompletion();
		}

		assertOriginalSnapshot(reportId.get(), post.version());
		assertSnapshotImages(reportId.get(), post.first().id(), post.second().id());
		assertThat(postVersion(post.id())).isGreaterThan(post.version());
		assertThat(worker.processNext()).isTrue();
		assertRetained(post.first());
	}

	@Test
	@DisplayName("#498-S9 [동시성] 삭제 작업의 배타 잠금이 풀린 뒤 신고가 글을 다시 읽고 남은 이미지만 저장한다")
	void reportWaitsForDeletionAndReadsCurrentSnapshot() throws Exception {
		var post = createPostWithImages();
		var afterFirstRead = new Pause();
		var beforeFileDeletion = new Pause();
		var reporterPid = new AtomicReference<Integer>();
		var workerPid = new AtomicReference<Integer>();
		var reportId = new AtomicReference<Long>();
		hooks.afterFirstRead.set(() -> {
			reporterPid.set(backendPid());
			afterFirstRead.stop();
		});
		hooks.beforeFileDeletion.set(() -> {
			workerPid.set(backendPid());
			beforeFileDeletion.stop();
		});
		hooks.afterNextTargetLoad(() -> clock.set(CAPTURED_AT.plusSeconds(3)));

		var reporter = startOtherThread("report-request", () -> reportId.set(reportViaHttp(post.id())));
		try {
			afterFirstRead.awaitStopped();
			clock.set(CAPTURED_AT.plusSeconds(1));
			inOtherThread(() -> removeFirstImage(post));
			var deletion = startOtherThread("media-deletion", () -> assertThat(worker.processNext()).isTrue());
			try {
				beforeFileDeletion.awaitStopped();
				assertThat(post.first().original()).exists();
				assertThat(post.first().thumbnail()).exists();
				afterFirstRead.resume();
				await().atMost(Duration.ofSeconds(10)).until(() -> jdbcTemplate.queryForObject("""
					SELECT EXISTS (SELECT 1 FROM pg_locks
					  WHERE pid = ? AND locktype = 'advisory' AND mode = 'ShareLock' AND NOT granted
					  AND ? = ANY (pg_blocking_pids(pid)))
					""", Boolean.class, reporterPid.get(), workerPid.get()));
				assertThat(reportId.get()).isNull();
				clock.set(CAPTURED_AT.plusSeconds(2));
			} finally {
				beforeFileDeletion.resume();
				deletion.awaitCompletion();
			}
		} finally {
			afterFirstRead.resume();
			reporter.awaitCompletion();
		}

		assertRemoved(post.first());
		assertSnapshot(reportId.get(), postVersion(post.id()), "수정한 글", "고친 본문", "CARE");
		assertSnapshotImages(reportId.get(), post.second().id());
		assertThat(jdbcTemplate.queryForObject("SELECT created_at FROM reports WHERE id = ?", Timestamp.class,
			reportId.get()).toInstant()).isEqualTo(CAPTURED_AT.plusSeconds(2));
	}

	// 목록의 현재 상태는 스냅샷이 아니라 끼어든 수정·삭제 뒤의 글을 따른다
	private void assertListedTargetState(Long reportId, TargetState expected) {
		var page = listReportsUseCase.list(new ListReportsQuery(ReportStatus.PENDING, 1, reportId + 1));
		assertThat(page.items()).extracting(ListReportItemResult::reportId, ListReportItemResult::snapshotTitle,
				ListReportItemResult::targetState)
			.containsExactly(tuple(reportId, "산책 후기", expected));
	}

	private void assertOriginalSnapshot(Long reportId, Long version) {
		assertSnapshot(reportId, version, "산책 후기", "공원 한 바퀴", "LIFE");
	}

	private void assertSnapshot(Long reportId, Long version, String title, String body, String category) {
		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM reports WHERE id = ?", reportId);
		assertThat(row).containsEntry("status", "PENDING")
			.containsEntry("target_author_id", AUTHOR)
			.containsEntry("snapshot_title", title)
			.containsEntry("snapshot_body", body)
			.containsEntry("snapshot_category_code", category)
			.containsEntry("snapshot_target_version", version);
	}

	private void assertSnapshotImages(Long reportId, Long... ids) {
		assertThat(jdbcTemplate.queryForList("""
			SELECT asset_id, sort_order FROM report_snapshot_attachment WHERE report_id = ? ORDER BY sort_order
			""", reportId)).containsExactlyElementsOf(IntStream.range(0, ids.length)
				.mapToObj(i -> Map.<String, Object>of("asset_id", ids[i], "sort_order", i)).toList());
	}

	private void assertDeferredDeletion(Image... images) {
		inOtherThread(() -> {
			for (int i = 0; i < images.length; i++) {
				assertThat(worker.processNext()).isTrue();
			}
			assertThat(worker.processNext()).isFalse();
		});
		for (Image image : images) {
			var asset = loadAssets.findById(image.id()).orElseThrow();
			assertThat(asset.getStatus()).isEqualTo(MediaUploadStatus.DELETING);
			assertThat(asset.getFilesRetainedAt()).isNull();
			assertThat(image.original()).exists();
			assertThat(image.thumbnail()).exists();
			assertThat(jdbcTemplate.queryForMap("""
				SELECT status, attempts, last_error, lease_until, next_attempt_at = ? AS scheduled_in_five_seconds
				FROM media_validation_jobs WHERE asset_id = ?
				""", Timestamp.from(clock.instant().plusSeconds(5)), image.id()))
				.containsEntry("status", "RETRY")
				.containsEntry("attempts", 0)
				.containsEntry("last_error", null)
				.containsEntry("lease_until", null)
				.containsEntry("scheduled_in_five_seconds", true);
		}
	}

	private void assertRetained(Image image) {
		var asset = loadAssets.findById(image.id()).orElseThrow();
		assertThat(asset.getStatus()).isEqualTo(MediaUploadStatus.DELETED);
		assertThat(asset.getFilesRetainedAt()).isNotNull();
		assertThat(image.original()).exists();
		assertThat(image.thumbnail()).exists();
	}

	private void assertRemoved(Image image) {
		var asset = loadAssets.findById(image.id()).orElseThrow();
		assertThat(asset.getStatus()).isEqualTo(MediaUploadStatus.DELETED);
		assertThat(asset.getFilesRetainedAt()).isNull();
		assertThat(image.original()).doesNotExist();
		assertThat(image.thumbnail()).doesNotExist();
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

	private PostWithImages createPostWithImages() throws IOException {
		Image first = readyImage();
		Image second = readyImage();
		Long postId = createPostUseCase.create(new CreatePostCommand(AUTHOR, "LIFE", "산책 후기", "공원 한 바퀴",
			List.of(first.id(), second.id())));
		return new PostWithImages(postId, postVersion(postId), first, second);
	}

	private Image readyImage() throws IOException {
		String key = UUID.randomUUID().toString();
		Path original = copyImage("sample.png", key + ".media");
		Path thumbnail = copyImage("sample.jpg", key + ".thumb");
		long size = Files.size(original);
		String sha = "a".repeat(64);
		Instant now = clock.instant();
		var asset = MediaAsset.create(AUTHOR, null, "COMMUNITY_POST_ATTACHMENT", "sample.png", "image/png", size,
			UUID.randomUUID().toString(), now);
		asset.begin(now);
		asset.received(new StoredUpload(size, sha), now);
		asset.validated(new VerifiedMedia(key, "image/png", size, sha, null, 1, 1, Files.size(thumbnail)), now);
		asset.temporaryRemoved(now);
		return new Image(saveAssets.save(asset).getId(), original, thumbnail);
	}

	private Path copyImage(String fixture, String filename) throws IOException {
		var target = storage.resolve("files").resolve(filename);
		try (var input = getClass().getResourceAsStream("/media/" + fixture)) {
			Files.copy(input, target);
		}
		return target;
	}

	private void removeFirstImage(PostWithImages post) {
		editPostUseCase.edit(new EditPostCommand(AUTHOR, post.id(), "CARE", "수정한 글", "고친 본문",
			List.of(post.second().id())));
	}

	private Long report(Long postId) {
		return createReportUseCase.create(new CreateReportCommand(REPORTER, "POST", postId, "SPAM", null));
	}

	private Long reportViaHttp(Long postId) throws Exception {
		var result = mockMvc.perform(post("/api/v1/reports").with(jwt().jwt(token -> token.subject(REPORTER.toString())))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"targetType":"POST","targetId":%d,"reasonType":"SPAM"}
				""".formatted(postId))).andExpect(status().isCreated()).andReturn();
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.reportId")).longValue();
	}

	private Long postVersion(Long postId) {
		return jdbcTemplate.queryForObject("SELECT version FROM posts WHERE id = ?", Long.class, postId);
	}

	private Integer backendPid() {
		return jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class);
	}

	private record Image(Long id, Path original, Path thumbnail) {
	}

	private record PostWithImages(Long id, Long version, Image first, Image second) {
	}

	// 다른 요청처럼 별도 스레드(별도 트랜잭션)에서 실행하고 커밋이 끝날 때까지 기다린다
	private static void inOtherThread(Request request) {
		startOtherThread("other-request", request).awaitCompletion();
	}

	private static OtherRequest startOtherThread(String name, Request request) {
		AtomicReference<Throwable> error = new AtomicReference<>();
		Thread thread = Thread.ofPlatform().daemon().name(name).start(() -> {
			try {
				request.run();
			}
			catch (Throwable e) {
				error.set(e);
			}
		});
		return new OtherRequest(thread, error);
	}

	@FunctionalInterface
	private interface Request {
		void run() throws Exception;
	}

	private record OtherRequest(Thread thread, AtomicReference<Throwable> error) {
		void awaitCompletion() {
			try {
				thread.join(10_000);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(e);
			}
			assertThat(thread.isAlive()).as("%s 요청이 10초 안에 끝나야 한다", thread.getName()).isFalse();
			assertThat(error.get()).as("%s 요청은 성공해야 한다", thread.getName()).isNull();
		}
	}

	private static final class Pause {
		private final CountDownLatch stopped = new CountDownLatch(1);
		private final CountDownLatch resumed = new CountDownLatch(1);

		void stop() {
			stopped.countDown();
			awaitLatch(resumed, 30);
		}

		void awaitStopped() {
			awaitLatch(stopped, 10);
		}

		void resume() {
			resumed.countDown();
		}

		private static void awaitLatch(CountDownLatch latch, int seconds) {
			try {
				assertThat(latch.await(seconds, TimeUnit.SECONDS)).as("%s초 안에 다음 단계에 도달해야 한다", seconds)
					.isTrue();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(e);
			}
		}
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
			return new LoadReportTargetPort() {
				@Override
				public Optional<List<Long>> loadAttachmentIds(TargetType type, Long targetId) {
					return delegate.loadAttachmentIds(type, targetId);
				}

				// 작성자를 잡기 전의 첫 읽기(잠글 이미지를 찾는 읽기)에는 훅을 걸지 않는다.
				// 훅은 작성자를 잡고 이미지를 잠근 뒤의 다시 읽기(스냅샷 읽기)에만 건다 (#583)
				@Override
				public Optional<ReportTarget> load(TargetType type, Long targetId) {
					var found = delegate.load(type, targetId);
					if (hooks.authorHeld()) {
						hooks.runAfterTargetLoad();
					}
					return found;
				}
			};
		}

		// 첫 읽기가 끝나고 작성자를 잡기 직전에 afterFirstRead 훅을 실행한다. 이미지를 잠그기 전이라 예전의
		// 첨부 목록 읽기 뒤와 같은 자리다. 잡은 뒤에는 트랜잭션이 끝날 때까지 스냅샷 읽기로 본다 (#583)
		@Bean
		@Primary
		HoldReportTargetAuthorPort hookedHoldReportTargetAuthorPort(
				@Qualifier("reportTargetAuthorAdapter") HoldReportTargetAuthorPort delegate, Hooks hooks) {
			return authorId -> {
				Hooks.run(hooks.afterFirstRead);
				delegate.hold(authorId);
				hooks.markAuthorHeld();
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

		@Bean
		@Primary
		SaveReportPort hookedSaveReportPort(@Qualifier("reportPersistenceAdapter") SaveReportPort delegate, Hooks hooks) {
			return (report, capturedAt) -> {
				Long id = delegate.save(report, capturedAt);
				Hooks.run(hooks.afterSave);
				return id;
			};
		}

		@Bean
		@Primary
		DeleteMediaFilesPort hookedDeleteMediaFilesPort(
				@Qualifier("volumeMediaUploadAdapter") DeleteMediaFilesPort delegate, Hooks hooks) {
			return (temporaryKey, storageKey) -> {
				Hooks.run(hooks.beforeFileDeletion);
				delegate.deleteAll(temporaryKey, storageKey);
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

	// 훅은 한 번만 실행한다. 훅이 시작한 별도 요청에는 같은 훅이 걸리지 않는다.
	static final class Hooks {

		private final AtomicReference<Runnable> afterFirstRead = new AtomicReference<>();
		// 이 스레드의 신고 트랜잭션이 작성자를 잡았는지. 트랜잭션이 끝나면 지운다
		private final ThreadLocal<Boolean> authorHeld = new ThreadLocal<>();
		private final AtomicReference<Runnable> afterTargetLoad = new AtomicReference<>();
		private final AtomicReference<Runnable> afterLatestLoad = new AtomicReference<>();
		private final AtomicReference<Runnable> afterSave = new AtomicReference<>();
		private final AtomicReference<Runnable> beforeFileDeletion = new AtomicReference<>();

		void afterNextTargetLoad(Runnable action) {
			afterTargetLoad.set(action);
		}

		void afterNextLatestLoad(Runnable action) {
			afterLatestLoad.set(action);
		}

		void markAuthorHeld() {
			authorHeld.set(true);
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCompletion(int status) {
					authorHeld.remove();
				}
			});
		}

		boolean authorHeld() {
			return Boolean.TRUE.equals(authorHeld.get());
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
