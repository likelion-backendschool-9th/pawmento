package com.pawmento.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.media.application.port.in.CleanupMediaUseCase;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.MediaUploadStatus;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.report.application.port.in.ClearReportSnapshotsUseCase;
import com.pawmento.report.application.port.in.PurgeExpiredReportSnapshotsUseCase;
import com.pawmento.support.PawmentoSpringTest;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)의 도메인별 정리 포트(#155-S35, #511)에 있다.
// 처리 1년 뒤 보관본 정리(#649-S1)는 docs/admin/report-management.md의 #649-S1에 있다.
// 회원 삭제와 묶는 것은 member의 마지막 PR이 한다. 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다.
// 신고는 대상과 회원을 FK로 묶지 않아(db/report-schema.sql) 신고 행을 DB에 직접 넣는다
@PawmentoSpringTest
@TestPropertySource(properties = "pawmento.report.snapshot-images.enabled=true")
class ReportSnapshotPurgeScenarioTest {

	@TempDir
	static Path storage;

	@DynamicPropertySource
	static void mediaStorage(DynamicPropertyRegistry registry) {
		registry.add("pawmento.media.root", storage::toString);
	}

	@Autowired
	private ClearReportSnapshotsUseCase clear;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private SaveMediaAssetPort saveAssets;

	@Autowired
	private LoadMediaAssetPort loadAssets;

	@Autowired
	private CleanupMediaUseCase cleanup;

	@Autowired
	private PurgeExpiredReportSnapshotsUseCase purgeExpired;

	@Test
	@DisplayName("#155-S35 그 회원 글에 대한 신고는 처리 대기·처리 완료 모두 보관본(제목·본문)이 비고 snapshot_cleared_at이 적히며, 신고 행과 상태·대상 작성자는 남는다. 그 회원이 한 신고와 다른 회원 글의 신고는 그대로이고, 하드 삭제 트랜잭션 밖에서는 부를 수 없다(Q6·Q7)")
	void clearOfAuthor() {
		long author = newId();
		long reporter = newId();
		long otherAuthor = newId();
		long pending = report(author, reporter, "PENDING");
		long resolved = report(author, reporter, "RESOLVED");
		long madeByAuthor = report(otherAuthor, author, "PENDING");
		long otherTarget = report(otherAuthor, reporter, "PENDING");

		assertThatThrownBy(() -> clear.clearOfAuthor(author)).as("트랜잭션 밖")
			.isInstanceOf(IllegalTransactionStateException.class);

		transaction.executeWithoutResult(status -> clear.clearOfAuthor(author));

		for (long id : new long[] { pending, resolved }) {
			Map<String, Object> row = row(id);
			assertThat(row.get("snapshot_title")).as("보관본 제목 id=%d", id).isNull();
			assertThat(row.get("snapshot_body")).as("보관본 본문 id=%d", id).isNull();
			assertThat(row.get("snapshot_cleared_at")).as("비운 시각 id=%d", id).isNotNull();
			assertThat(row.get("target_author_id")).as("대상 작성자 id=%d", id).isEqualTo(author);
			// 관리자가 먼저 읽어 둔 신고를 저장하면 @Version으로 거절되게 버전을 올린다
			assertThat(row.get("version")).as("버전 id=%d", id).isEqualTo(1L);
		}
		assertThat(row(pending).get("status")).as("처리 대기 상태").isEqualTo("PENDING");
		assertThat(row(resolved).get("status")).as("처리 완료 상태").isEqualTo("RESOLVED");
		for (long id : new long[] { madeByAuthor, otherTarget }) {
			Map<String, Object> row = row(id);
			assertThat(row.get("snapshot_title")).as("그대로인 보관본 id=%d", id).isEqualTo("신고된 글");
			assertThat(row.get("snapshot_cleared_at")).as("비우지 않음 id=%d", id).isNull();
		}
	}

	@Test
	@DisplayName("#155-S35 탈퇴 회원의 신고 이미지 참조를 지우고 다른 신고가 가리키지 않는 파일만 정리한다")
	void releasesOnlyImagesWithoutRemainingReports() throws IOException {
		long author = newId();
		long reporter = newId();
		long authorReport = report(author, reporter, "PENDING");
		long otherReport = report(newId(), reporter, "PENDING");
		var retainedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		var sole = retainedImage(author, retainedAt);
		var shared = retainedImage(author, retainedAt);
		attachSnapshotImage(authorReport, sole.id(), 0);
		attachSnapshotImage(authorReport, shared.id(), 1);
		attachSnapshotImage(otherReport, shared.id(), 0);

		transaction.executeWithoutResult(status -> clear.clearOfAuthor(author));

		String attachments = "select asset_id from report_snapshot_attachment where report_id = ?";
		assertThat(jdbcTemplate.queryForList(attachments, Long.class, authorReport)).isEmpty();
		assertThat(jdbcTemplate.queryForList(attachments, Long.class, otherReport)).containsExactly(shared.id());

		cleanup.cleanup();

		var released = loadAssets.findById(sole.id()).orElseThrow();
		assertThat(released.getStatus()).isEqualTo(MediaUploadStatus.DELETED);
		assertThat(released.getFilesRetainedAt()).isNull();
		assertThat(sole.original()).doesNotExist();
		assertThat(sole.thumbnail()).doesNotExist();
		assertThat(loadAssets.findById(shared.id()).orElseThrow().getFilesRetainedAt()).isEqualTo(retainedAt);
		assertThat(shared.original()).exists();
		assertThat(shared.thumbnail()).exists();
	}

	@Test
	@DisplayName("#649-S1 처리·기각한 지 1년 지난 신고는 보관본 제목·본문·상세 사유·이미지 참조를 지우고 신고 행과 처리 결과는 남긴다. 처리 시각이 없는 예전 기각은 접수 시각으로 보고, 하드 삭제로 보관본만 비운 신고는 상세 사유만 지운다. 1년이 안 된 신고와 처리 대기 신고는 그대로이고, 다시 돌려도 이미 지운 신고는 바꾸지 않는다")
	void purgesSnapshotsOneYearAfterDecision() throws IOException {
		long author = newId();
		long reporter = newId();
		long expired = report(author, reporter, "RESOLVED");
		decidedAgo(expired, "1 year 1 day");
		long recent = report(author, reporter, "DISMISSED");
		decidedAgo(recent, "364 days");
		long pending = report(author, reporter, "PENDING");
		jdbcTemplate.update("update reports set created_at = now() - interval '2 years' where id = ?", pending);
		long clearedByHardDelete = report(author, reporter, "DISMISSED");
		decidedAgo(clearedByHardDelete, "2 years");
		jdbcTemplate.update("""
				update reports set snapshot_title = null, snapshot_body = null,
				  snapshot_cleared_at = now() - interval '1 year' where id = ?
				""", clearedByHardDelete);
		Object hardDeleteClearedAt = row(clearedByHardDelete).get("snapshot_cleared_at");
		// 처리 API가 생기기 전 DB에서 바꾼 기각: 처리 필드가 비어 있다
		long legacy = report(author, reporter, "PENDING");
		jdbcTemplate.update("update reports set status = 'DISMISSED', created_at = now() - interval '2 years' where id = ?",
				legacy);
		for (long id : new long[] { expired, recent, pending, clearedByHardDelete, legacy }) {
			jdbcTemplate.update("update reports set reason_detail = '상세 사유' where id = ?", id);
		}
		var retainedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		var expiredImage = retainedImage(author, retainedAt);
		var recentImage = retainedImage(author, retainedAt);
		attachSnapshotImage(expired, expiredImage.id(), 0);
		attachSnapshotImage(recent, recentImage.id(), 0);

		purgeExpired.purgeExpired();

		for (long id : new long[] { expired, legacy }) {
			Map<String, Object> row = row(id);
			assertThat(row.get("snapshot_title")).as("보관본 제목 id=%d", id).isNull();
			assertThat(row.get("snapshot_body")).as("보관본 본문 id=%d", id).isNull();
			assertThat(row.get("reason_detail")).as("상세 사유 id=%d", id).isNull();
			assertThat(row.get("snapshot_cleared_at")).as("비운 시각 id=%d", id).isNotNull();
			assertThat(row.get("version")).as("버전 id=%d", id).isEqualTo(1L);
		}
		assertThat(row(expired)).containsEntry("status", "RESOLVED").containsEntry("processed_by", 1L)
			.containsEntry("resolution_note", "처리").containsEntry("target_author_id", author);
		assertThat(row(legacy)).containsEntry("status", "DISMISSED").containsEntry("processed_at", null);
		assertThat(row(clearedByHardDelete)).containsEntry("reason_detail", null)
			.containsEntry("snapshot_cleared_at", hardDeleteClearedAt).containsEntry("version", 1L);
		for (long id : new long[] { recent, pending }) {
			Map<String, Object> row = row(id);
			assertThat(row).as("그대로인 신고 id=%d", id).containsEntry("snapshot_title", "신고된 글")
				.containsEntry("reason_detail", "상세 사유").containsEntry("snapshot_cleared_at", null)
				.containsEntry("version", 0L);
		}
		String attachments = "select asset_id from report_snapshot_attachment where report_id = ?";
		assertThat(jdbcTemplate.queryForList(attachments, Long.class, expired)).isEmpty();
		assertThat(jdbcTemplate.queryForList(attachments, Long.class, recent)).containsExactly(recentImage.id());

		cleanup.cleanup();
		assertThat(loadAssets.findById(expiredImage.id()).orElseThrow().getStatus())
			.isEqualTo(MediaUploadStatus.DELETED);
		assertThat(expiredImage.original()).doesNotExist();
		assertThat(recentImage.original()).exists();

		purgeExpired.purgeExpired();
		for (long id : new long[] { expired, legacy, clearedByHardDelete }) {
			assertThat(row(id).get("version")).as("다시 돌려도 그대로 id=%d", id).isEqualTo(1L);
		}
	}

	@Test
	@DisplayName("#649-S1 [동시성] 이미지가 있는 만료 신고를 회원 하드 삭제와 만료 정리가 동시에 비워도, 둘 다 신고 행을 먼저 잠가 교착 없이 끝나고 보관본·상세 사유·이미지 참조가 모두 지워진다")
	void purgeAndHardDeleteShareLockOrder() throws Exception {
		long author = newId();
		long reportId = report(author, newId(), "RESOLVED");
		decidedAgo(reportId, "2 years");
		jdbcTemplate.update("update reports set reason_detail = '상세 사유' where id = ?", reportId);
		attachSnapshotImage(reportId, retainedImage(author, Instant.now().truncatedTo(ChronoUnit.SECONDS)).id(), 0);

		CountDownLatch reportLocked = new CountDownLatch(1);
		CountDownLatch purgeWaiting = new CountDownLatch(1);
		AtomicReference<Throwable> hardDeleteError = new AtomicReference<>();
		AtomicReference<Throwable> purgeError = new AtomicReference<>();
		// 하드 삭제(clearOfAuthor)는 신고 행을 먼저 갱신한다. 그 첫 단계를 끝낸 상태를 행 잠금으로 붙잡아 둔다
		Thread hardDelete = new Thread(() -> {
			try {
				transaction.executeWithoutResult(status -> {
					jdbcTemplate.queryForList("select id from reports where id = ? for update", Long.class, reportId);
					reportLocked.countDown();
					await(purgeWaiting);
					clear.clearOfAuthor(author);
				});
			}
			catch (Throwable e) {
				hardDeleteError.set(e);
			}
		}, "hard-delete");
		hardDelete.start();
		assertThat(reportLocked.await(10, TimeUnit.SECONDS)).as("하드 삭제가 신고 행을 잠가야 한다").isTrue();

		Thread purge = new Thread(() -> {
			try {
				purgeExpired.purgeExpired();
			}
			catch (Throwable e) {
				purgeError.set(e);
			}
		}, "purge-expired");
		purge.start();
		// 만료 정리가 신고 행 잠금을 기다리기 시작한 뒤 하드 삭제가 이미지 참조를 지운다.
		// 예전 순서(이미지 참조 → 신고 행)면 만료 정리가 이미지 참조를 쥔 채 기다려 여기서 교착된다
		awaitReportLockWait();
		purgeWaiting.countDown();
		hardDelete.join(15_000);
		purge.join(15_000);

		assertThat(hardDelete.isAlive()).isFalse();
		assertThat(purge.isAlive()).isFalse();
		assertThat(hardDeleteError.get()).as("하드 삭제는 교착 없이 커밋돼야 한다").isNull();
		assertThat(purgeError.get()).as("만료 정리는 교착 없이 커밋돼야 한다").isNull();
		assertThat(row(reportId)).containsEntry("snapshot_title", null).containsEntry("snapshot_body", null)
			.containsEntry("reason_detail", null).containsEntry("status", "RESOLVED")
			.extractingByKey("snapshot_cleared_at").isNotNull();
		assertThat(jdbcTemplate.queryForObject("select count(*) from report_snapshot_attachment where report_id = ?",
				Long.class, reportId)).isZero();
	}

	@Test
	@DisplayName("#649-S1 [동시성] 같은 작성자의 만료 신고 두 건을 회원 하드 삭제와 만료 정리가 함께 비워도, 둘 다 신고 ID 오름차순으로 잠가 교착 없이 끝나고 두 신고의 보관본·상세 사유가 지워진다")
	void purgeAndHardDeleteLockReportsInIdOrder() throws Exception {
		long author = newId();
		long first = nextReportId();
		long second = nextReportId();
		// ID가 큰 신고를 먼저 넣어 테이블에서도 앞에 둔다. 순서 없는 일괄 UPDATE는 뒤 신고(second)를 먼저 잠근다
		for (long id : new long[] { second, first }) {
			jdbcTemplate.update("""
					insert into reports (id, target_type, target_id, target_author_id, reporter_id, status, reason_type,
						reason_detail, snapshot_title, snapshot_body, snapshot_category_code, snapshot_target_version,
						created_at, version, processed_by, processed_at, resolution_note)
					values (?, 'POST', ?, ?, ?, 'DISMISSED', 'SPAM', '상세 사유', '신고된 글', '신고된 본문', 'CARE', 0,
						now() - interval '2 years 1 day', 0, 1, now() - interval '2 years', '처리')
					""", id, newId(), author, newId());
		}

		CountDownLatch firstLocked = new CountDownLatch(1);
		CountDownLatch purgeWaiting = new CountDownLatch(1);
		AtomicReference<Throwable> hardDeleteError = new AtomicReference<>();
		AtomicReference<Throwable> purgeError = new AtomicReference<>();
		// 하드 삭제(clearOfAuthor)가 ID 순서로 앞 신고를 잠근 상태를 붙잡아 둔다
		Thread hardDelete = new Thread(() -> {
			try {
				transaction.executeWithoutResult(status -> {
					jdbcTemplate.queryForList("select id from reports where id = ? for update", Long.class, first);
					firstLocked.countDown();
					await(purgeWaiting);
					clear.clearOfAuthor(author);
				});
			}
			catch (Throwable e) {
				hardDeleteError.set(e);
			}
		}, "hard-delete");
		hardDelete.start();
		assertThat(firstLocked.await(10, TimeUnit.SECONDS)).as("하드 삭제가 앞 신고를 잠가야 한다").isTrue();

		Thread purge = new Thread(() -> {
			try {
				purgeExpired.purgeExpired();
			}
			catch (Throwable e) {
				purgeError.set(e);
			}
		}, "purge-expired");
		purge.start();
		// 만료 정리가 앞 신고를 기다리기 시작한 뒤 하드 삭제가 뒤 신고를 잠근다.
		// 만료 정리가 뒤 신고를 먼저 잠갔다면 두 트랜잭션이 서로를 기다려 여기서 교착된다 (PR #1101 리뷰)
		awaitReportLockWait();
		purgeWaiting.countDown();
		hardDelete.join(15_000);
		purge.join(15_000);

		assertThat(hardDelete.isAlive()).isFalse();
		assertThat(purge.isAlive()).isFalse();
		assertThat(hardDeleteError.get()).as("하드 삭제는 교착 없이 커밋돼야 한다").isNull();
		assertThat(purgeError.get()).as("만료 정리는 교착 없이 커밋돼야 한다").isNull();
		for (long id : new long[] { first, second }) {
			assertThat(row(id)).as("id=%d", id).containsEntry("snapshot_title", null)
				.containsEntry("snapshot_body", null).containsEntry("reason_detail", null)
				.containsEntry("status", "DISMISSED").extractingByKey("snapshot_cleared_at").isNotNull();
		}
	}

	// 만료 정리가 신고 행 잠금을 기다리기 시작할 때까지 본다. 기다리는 문장이 잠금 조회일 수도 갱신일 수도 있어
	// 아직 얻지 못한 잠금으로 본다
	private void awaitReportLockWait() throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (System.nanoTime() < deadline) {
			Integer waiting = jdbcTemplate.queryForObject("select count(*) from pg_locks where not granted",
					Integer.class);
			if (waiting != null && waiting > 0) {
				return;
			}
			Thread.sleep(20);
		}
		throw new AssertionError("만료 정리가 10초 안에 신고 행 잠금을 기다리지 않았다");
	}

	private static void await(CountDownLatch latch) {
		try {
			if (!latch.await(10, TimeUnit.SECONDS)) {
				throw new AssertionError("다른 스레드를 10초 안에 만나지 못했다");
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	// 처리 시각을 지금보다 ago만큼 앞으로 옮긴다. 접수는 그 하루 전이다
	private void decidedAgo(long reportId, String ago) {
		jdbcTemplate.update("""
				update reports set processed_at = now() - cast(? as interval),
				  created_at = now() - cast(? as interval) - interval '1 day' where id = ?
				""", ago, ago, reportId);
	}

	private void attachSnapshotImage(long reportId, long assetId, int order) {
		jdbcTemplate.update("insert into report_snapshot_attachment (report_id, asset_id, sort_order) values (?, ?, ?)",
				reportId, assetId, order);
	}

	private RetainedImage retainedImage(long authorId, Instant retainedAt) throws IOException {
		String key = UUID.randomUUID().toString();
		Path files = Files.createDirectories(storage.resolve("files"));
		Path original = files.resolve(key + ".media");
		Path thumbnail = files.resolve(key + ".thumb");
		try (var png = getClass().getResourceAsStream("/media/sample.png");
				var jpg = getClass().getResourceAsStream("/media/sample.jpg")) {
			Files.copy(png, original);
			Files.copy(jpg, thumbnail);
		}
		var old = FileTime.from(retainedAt.minus(Duration.ofHours(48)));
		Files.setLastModifiedTime(original, old);
		Files.setLastModifiedTime(thumbnail, old);

		long size = Files.size(original);
		String sha = "a".repeat(64);
		var asset = MediaAsset.create(authorId, null, "COMMUNITY_POST_ATTACHMENT", "sample.png", "image/png",
				size, UUID.randomUUID().toString(), retainedAt);
		asset.begin(retainedAt);
		asset.received(new StoredUpload(size, sha), retainedAt);
		asset.validated(new VerifiedMedia(key, "image/png", size, sha, null, 1, 1, Files.size(thumbnail)), retainedAt);
		asset.requestDeletion(retainedAt);
		asset.deletedKeepingFiles(retainedAt);
		return new RetainedImage(saveAssets.save(asset).getId(), original, thumbnail);
	}

	private record RetainedImage(long id, Path original, Path thumbnail) {
	}

	// 대상 작성자의 글을 다른 회원이 신고한 행을 넣는다. 회원·글은 FK가 없어 임의의 id를 쓴다
	private long report(long targetAuthorId, long reporterId, String status) {
		return jdbcTemplate.queryForObject("""
				insert into reports (target_type, target_id, target_author_id, reporter_id, status, reason_type,
					snapshot_title, snapshot_body, snapshot_category_code, snapshot_target_version, created_at, version,
					processed_by, processed_at, resolution_note)
				values ('POST', ?, ?, ?, ?, 'SPAM', '신고된 글', '신고된 본문', 'CARE', 0, now(), 0,
					case when ? = 'PENDING' then null else 1 end, case when ? = 'PENDING' then null else now() end,
					case when ? = 'PENDING' then null else '처리' end)
				returning id
				""", Long.class, newId(), targetAuthorId, reporterId, status, status, status, status);
	}

	private long nextReportId() {
		return jdbcTemplate.queryForObject("select nextval(pg_get_serial_sequence('reports', 'id'))", Long.class);
	}

	private Map<String, Object> row(long id) {
		return jdbcTemplate.queryForMap("select * from reports where id = ?", id);
	}

	// 테스트끼리 같은 DB를 쓰므로 겹치지 않는 큰 id를 쓴다
	private static long newId() {
		return ThreadLocalRandom.current().nextLong(1_000_000_000L, Long.MAX_VALUE / 2);
	}

}
