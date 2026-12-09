package com.pawmento.report;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.EditPostCommand;
import com.pawmento.community.application.port.in.EditPostUseCase;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.report.application.port.in.ClearReportSnapshotsUseCase;
import com.pawmento.report.application.port.in.DecideReportCommand;
import com.pawmento.report.application.port.in.DecideReportUseCase;
import com.pawmento.report.application.port.out.DecideReportPort;
import com.pawmento.report.application.port.out.FindSameTargetReportsPort;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 같은 글 신고 묶어 처리 (docs/admin/report-same-target.md #1088-S1~S8, S11).
// 테스트마다 새 회원·글·신고를 만들고 그 행만 확인한다
@PawmentoSpringTest
@AutoConfigureMockMvc
class AdminReportSameTargetScenarioTest {

	private static final String ADMIN_REPORTS = "/api/v1/admin/reports";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;
	@Autowired SignUpMemberUseCase members;
	@Autowired SignUpTokens signUpTokens;
	@Autowired PetRegistrationPhotos pets;
	@Autowired CreatePostUseCase createPost;
	@Autowired EditPostUseCase editPost;
	@Autowired DecideReportUseCase decideReport;
	// 공통 spy인 reportPersistenceAdapter다
	@Autowired DecideReportPort decisions;
	@Autowired ClearReportSnapshotsUseCase clearSnapshots;
	// 같은 공통 spy다
	@Autowired FindSameTargetReportsPort sameTarget;
	@Autowired PlatformTransactionManager transactionManager;

	private final AtomicReference<Runnable> afterFirstDecide = new AtomicReference<>();

	@AfterEach
	void clearHook() {
		afterFirstDecide.set(null);
	}

	@Test
	@DisplayName("#1088-S1 목록의 각 신고에 같은 대상의 지금 대기 신고 수가 실리고, 기각된 신고에도 남은 대기 수가 실린다")
	void listCarriesTargetPendingCount() throws Exception {
		// 목록은 모든 신고를 보므로 다른 테스트가 남긴 행(알 수 없는 사유 등)을 비운다. AdminReportListScenarioTest와 같다
		jdbc.execute("TRUNCATE report_snapshot_attachment, reports");
		Cookie admin = session(member(MemberRole.ADMIN), MemberRole.ADMIN);
		long author = author();
		long p = newPost(author);
		long q = newPost(author);
		long a = report(p, author, member(MemberRole.USER), 0);
		long b = report(p, author, member(MemberRole.USER), 0);
		long c = report(p, author, member(MemberRole.USER), 0);
		long d = report(q, author, member(MemberRole.USER), 0);
		long e = report(p, author, member(MemberRole.USER), 0);
		jdbc.update("""
				UPDATE reports SET status = 'DISMISSED', version = 1, processed_at = now(),
				  processed_by = reporter_id, resolution_note = '정상' WHERE id = ?
				""", e);

		var pending = mvc.perform(get(ADMIN_REPORTS).queryParam("size", "50").cookie(admin))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(UTF_8);
		for (long id : List.of(a, b, c)) {
			assertThat(pendingCount(pending, id)).as("대기 신고 %d", id).isEqualTo(3);
		}
		assertThat(pendingCount(pending, d)).isEqualTo(1);

		var dismissed = mvc.perform(get(ADMIN_REPORTS).queryParam("status", "DISMISSED").queryParam("size", "50")
			.cookie(admin)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(UTF_8);
		assertThat(pendingCount(dismissed, e)).isEqualTo(3);
	}

	@Test
	@DisplayName("#1088-S1 [동시성] 목록을 읽은 뒤 대기 수를 세기 전에 다른 관리자가 같은 글 신고를 모두 기각해도, 목록에 대기로 실린 신고의 대기 수는 목록과 같은 시점의 값이다")
	void listAndCountReadOneSnapshot() throws Exception {
		jdbc.execute("TRUNCATE report_snapshot_attachment, reports");
		Cookie admin = session(member(MemberRole.ADMIN), MemberRole.ADMIN);
		long author = author();
		long p = newPost(author);
		long a = report(p, author, member(MemberRole.USER), 0);
		long b = report(p, author, member(MemberRole.USER), 0);
		// 목록 조회와 대기 수 집계 사이에 다른 트랜잭션이 그 글의 대기 신고를 모두 기각하고 커밋한다 (PR #1101 리뷰)
		doAnswer(invocation -> {
			Thread other = new Thread(() -> jdbc.update("""
					UPDATE reports SET status = 'DISMISSED', version = 1, processed_at = now(),
					  processed_by = reporter_id, resolution_note = '정상' WHERE target_type = 'POST' AND target_id = ?
					""", p), "admin-b");
			other.start();
			other.join(10_000);
			return invocation.callRealMethod();
		}).when(sameTarget).countPending(any());

		var body = mvc.perform(get(ADMIN_REPORTS).queryParam("size", "50").cookie(admin))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(UTF_8);

		assertThat(jdbc.queryForObject("SELECT count(*) FROM reports WHERE status = 'PENDING'", Long.class))
			.as("집계 전에 기각이 커밋됐다").isZero();
		for (long id : List.of(a, b)) {
			assertThat(pendingCount(body, id)).as("대기 신고 %d", id).isEqualTo(2);
		}
	}

	@Test
	@DisplayName("#1088-S2 상세에 같은 대상의 다른 대기 신고가 ID 순서로 실리고, 다른 버전 신고는 sameVersion이 false이며 신고자·사유 상세는 없다")
	void detailCarriesSamePending() throws Exception {
		Cookie admin = session(member(MemberRole.ADMIN), MemberRole.ADMIN);
		var given = threeVersionedReports();
		// A의 보관본은 만료되어 비워졌다
		jdbc.update("UPDATE reports SET snapshot_title = NULL, snapshot_body = NULL, snapshot_cleared_at = now() "
				+ "WHERE id = ?", given.a());

		mvc.perform(get(ADMIN_REPORTS + "/" + given.c()).cookie(admin)).andExpect(status().isOk())
			.andExpect(jsonPath("$.samePending[*].reportId").value(contains((int) given.a(), (int) given.b())))
			.andExpect(jsonPath("$.samePending[0].sameVersion").value(true))
			.andExpect(jsonPath("$.samePending[1].sameVersion").value(false))
			.andExpect(jsonPath("$.samePending[0].version").value(0))
			.andExpect(jsonPath("$.samePending[0].reasonType").value("SPAM"))
			.andExpect(jsonPath("$.samePending[0].createdAt").isString())
			.andExpect(jsonPath("$.samePending[0].mine").value(false))
			.andExpect(jsonPath("$.samePending[0].reporterId").doesNotExist())
			.andExpect(jsonPath("$.samePending[0].reasonDetail").doesNotExist())
			.andExpect(jsonPath("$.samePendingMore").value(false))
			.andExpect(jsonPath("$.alsoDecidedCount").value((Object) null));
	}

	@Test
	@DisplayName("#1088-S3 묶어서 처리하면 글을 한 번 숨기고 세 신고가 같은 처리자·시각·메모로 RESOLVED가 되며 alsoDecidedCount는 2다")
	void resolvesBundle() throws Exception {
		long adminId = member(MemberRole.ADMIN);
		Cookie admin = session(adminId, MemberRole.ADMIN);
		var given = threeVersionedReports();

		decide(admin, given.c(), "RESOLVED", 2L, "반복 신고 확인", refs(given.a(), 0, given.b(), 0))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RESOLVED"))
			.andExpect(jsonPath("$.targetState").value("HIDDEN"))
			.andExpect(jsonPath("$.alsoDecidedCount").value(2))
			.andExpect(jsonPath("$.samePending").isEmpty());

		Map<String, Object> c = row(given.c());
		assertThat(c).containsEntry("status", "RESOLVED").containsEntry("processed_by", adminId)
			.containsEntry("resolution_note", "반복 신고 확인").containsEntry("version", 1L);
		assertThat(row(given.a())).isEqualTo(c);
		assertThat(row(given.b())).isEqualTo(c);
		// 숨김은 한 번이라 글 버전이 하나만 오른다
		assertThat(postRow(given.postId())).containsEntry("version", 3L).extractingByKey("hidden_at").isNotNull();
	}

	@Test
	@DisplayName("#1088-S4 묶어서 기각하면 두 신고가 DISMISSED이고 글은 공개 그대로다")
	void dismissesBundle() throws Exception {
		Cookie admin = session(member(MemberRole.ADMIN), MemberRole.ADMIN);
		long author = author();
		long q = newPost(author);
		long d = report(q, author, member(MemberRole.USER), 0);
		long f = report(q, author, member(MemberRole.USER), 0);

		decide(admin, d, "DISMISSED", null, "정상 글", refs(f, 0)).andExpect(status().isOk())
			.andExpect(jsonPath("$.alsoDecidedCount").value(1));

		assertThat(row(d)).containsEntry("status", "DISMISSED");
		assertThat(row(f)).containsEntry("status", "DISMISSED").containsEntry("resolution_note", "정상 글");
		assertThat(postRow(q)).containsEntry("version", 0L).containsEntry("hidden_at", null);
	}

	@Test
	@DisplayName("#1088-S5 묶은 신고 하나가 그 사이 처리됐거나 다른 글·없는 신고면 409이고 이 신고·묶은 신고·글이 그대로다")
	void staleBundleRollsBack() throws Exception {
		long x = member(MemberRole.ADMIN);
		Cookie adminX = session(x, MemberRole.ADMIN);
		long y = member(MemberRole.ADMIN);
		var given = threeVersionedReports();
		decideReport.decide(new DecideReportCommand(given.b(), y, "DISMISSED", 0L, null, "Y의 기각", List.of()));
		Map<String, Object> bBefore = row(given.b());
		long otherPost = newPost(given.author());
		long elsewhere = report(otherPost, given.author(), member(MemberRole.USER), 0);

		for (String alsoDecide : List.of(refs(given.a(), 0, given.b(), 0), refs(given.a(), 0, elsewhere, 0),
				refs(given.a(), 0, Long.MAX_VALUE, 0))) {
			decide(adminX, given.c(), "RESOLVED", 2L, "숨김", alsoDecide).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));
			assertThat(row(given.a())).containsEntry("status", "PENDING").containsEntry("version", 0L);
			assertThat(row(given.c())).containsEntry("status", "PENDING").containsEntry("version", 0L);
			assertThat(row(elsewhere)).containsEntry("status", "PENDING");
			assertThat(row(given.b())).isEqualTo(bBefore);
			assertThat(postRow(given.postId())).containsEntry("version", 2L).containsEntry("hidden_at", null);
		}
	}

	@Test
	@DisplayName("#1088-S6 상세를 연 뒤 들어온 같은 글 신고는 요청에 없어 대기로 남고 처리 응답의 samePending에 보인다")
	void laterReportStaysPending() throws Exception {
		Cookie admin = session(member(MemberRole.ADMIN), MemberRole.ADMIN);
		var given = threeVersionedReports();
		long h = report(given.postId(), given.author(), member(MemberRole.USER), 2);

		decide(admin, given.c(), "RESOLVED", 2L, "숨김", refs(given.a(), 0, given.b(), 0)).andExpect(status().isOk())
			.andExpect(jsonPath("$.alsoDecidedCount").value(2))
			.andExpect(jsonPath("$.samePending[*].reportId").value(contains((int) h)));

		assertThat(row(h)).containsEntry("status", "PENDING").containsEntry("version", 0L);
	}

	@Test
	@DisplayName("#1088-S7 처리자가 신고한 같은 글 신고는 mine이 true이고, 그 신고를 묶어 보내면 403이며 아무것도 바뀌지 않는다")
	void ownReportInBundleIsDenied() throws Exception {
		long x = member(MemberRole.ADMIN);
		Cookie adminX = session(x, MemberRole.ADMIN);
		long author = author();
		long p = newPost(author);
		long a = report(p, author, member(MemberRole.USER), 0);
		long b = report(p, author, x, 0);
		long c = report(p, author, member(MemberRole.USER), 0);

		mvc.perform(get(ADMIN_REPORTS + "/" + c).cookie(adminX)).andExpect(status().isOk())
			.andExpect(jsonPath("$.samePending[*].reportId").value(contains((int) a, (int) b)))
			.andExpect(jsonPath("$.samePending[0].mine").value(false))
			.andExpect(jsonPath("$.samePending[1].mine").value(true));

		decide(adminX, c, "RESOLVED", 0L, "숨김", refs(a, 0, b, 0)).andExpect(status().isForbidden());
		for (long id : List.of(a, b, c)) {
			assertThat(row(id)).containsEntry("status", "PENDING").containsEntry("version", 0L);
		}
		assertThat(postRow(p)).containsEntry("hidden_at", null);

		decide(adminX, c, "RESOLVED", 0L, "숨김", refs(a, 0)).andExpect(status().isOk())
			.andExpect(jsonPath("$.alsoDecidedCount").value(1));
		assertThat(row(a)).containsEntry("status", "RESOLVED");
		assertThat(row(b)).containsEntry("status", "PENDING");
	}

	@Test
	@DisplayName("#1088-S8 묶음이 50건 초과·중복·자기 자신·0 이하 ID·음수 버전·문자열 ID면 400이고, 없거나 빈 배열이면 한 건만 처리한다")
	void invalidBundleIsRejected() throws Exception {
		Cookie admin = session(member(MemberRole.ADMIN), MemberRole.ADMIN);
		long author = author();
		long p = newPost(author);
		long a = report(p, author, member(MemberRole.USER), 0);
		long c = report(p, author, member(MemberRole.USER), 0);
		String fiftyOne = LongStream.rangeClosed(1, 51).mapToObj(id -> "{\"reportId\":%d,\"version\":0}".formatted(id))
			.collect(Collectors.joining(",", "[", "]"));

		for (String alsoDecide : List.of(fiftyOne, refs(a, 0, a, 0), refs(c, 0), refs(0, 0),
				"[{\"reportId\":-1,\"version\":0}]", "[{\"reportId\":%d,\"version\":-1}]".formatted(a),
				"[{\"reportId\":\"%d\",\"version\":0}]".formatted(a), "[{\"reportId\":%d,\"version\":0.5}]".formatted(a),
				"[null]")) {
			decide(admin, c, "RESOLVED", 0L, "숨김", alsoDecide).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"));
		}
		assertThat(row(a)).containsEntry("status", "PENDING");
		assertThat(row(c)).containsEntry("status", "PENDING");
		assertThat(postRow(p)).containsEntry("hidden_at", null);

		decide(admin, c, "DISMISSED", null, "정상", "[]").andExpect(status().isOk())
			.andExpect(jsonPath("$.alsoDecidedCount").value(0));
		mvc.perform(patch(ADMIN_REPORTS + "/" + a).cookie(admin).contentType(MediaType.APPLICATION_JSON)
			.content("{\"resolution\":\"DISMISSED\",\"version\":0,\"targetVersion\":null,\"note\":\"정상\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.alsoDecidedCount").value(0));
	}

	@Test
	@DisplayName("#1088-S11 [동시성] 묶어 기각이 앞 신고를 갱신한 뒤 하드 삭제의 보관본 정리가 시작돼도, 정리는 ID 순서로 잠가 교착 없이 기각 뒤에 끝난다")
	void bundleAndHardDeleteClearDoNotDeadlock() throws Exception {
		long admin = member(MemberRole.ADMIN);
		long author = author();
		long q = newPost(author);
		long d = report(q, author, member(MemberRole.USER), 0);
		long f = report(q, author, member(MemberRole.USER), 0);
		AtomicReference<Throwable> clearError = new AtomicReference<>();
		AtomicReference<Throwable> decideError = new AtomicReference<>();
		CountDownLatch clearStarted = new CountDownLatch(1);
		Thread[] clear = new Thread[1];
		doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			Runnable action = afterFirstDecide.getAndSet(null);
			if (action != null) {
				action.run();
			}
			return result;
		}).when(decisions).decide(anyLong(), anyLong(), any(), anyLong(), any(), any());
		// 처리가 D를 갱신한 직후, F를 갱신하기 전에 하드 삭제의 보관본 정리를 시작하고 그 정리가 잠금을 기다릴 때까지 둔다
		afterFirstDecide.set(() -> {
			clear[0] = new Thread(() -> {
				try {
					new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
						clearStarted.countDown();
						clearSnapshots.clearOfAuthor(author);
					});
				}
				catch (Throwable e) {
					clearError.set(e);
				}
			}, "hard-delete");
			clear[0].start();
			awaitReportLockWait();
		});

		Thread decider = new Thread(() -> {
			try {
				decideReport.decide(new DecideReportCommand(d, admin, "DISMISSED", 0L, null, "정상 글",
						List.of(new DecideReportCommand.ReportRef(f, 0L))));
			}
			catch (Throwable e) {
				decideError.set(e);
			}
		}, "admin-a");
		decider.start();
		decider.join(15_000);
		assertThat(clearStarted.await(1, TimeUnit.SECONDS)).isTrue();
		clear[0].join(15_000);

		assertThat(decider.isAlive()).isFalse();
		assertThat(clear[0].isAlive()).isFalse();
		assertThat(clearError.get()).as("하드 삭제는 교착 없이 커밋돼야 한다").isNull();
		assertThat(decideError.get()).as("묶어 기각은 교착 없이 커밋돼야 한다").isNull();
		for (long id : List.of(d, f)) {
			assertThat(jdbc.queryForMap("SELECT status, snapshot_title, snapshot_cleared_at FROM reports WHERE id = ?",
					id))
				.containsEntry("status", "DISMISSED").containsEntry("snapshot_title", null)
				.extractingByKey("snapshot_cleared_at").isNotNull();
		}
	}

	// 하드 삭제의 보관본 정리가 신고 행 잠금을 기다리기 시작할 때까지 본다
	private void awaitReportLockWait() {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (System.nanoTime() < deadline) {
			// 대기 중 세션의 query 열은 앞 문장이 남아 있을 수 있어, 아직 얻지 못한 잠금으로 본다
			Integer waiting = jdbc.queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class);
			if (waiting != null && waiting > 0) {
				return;
			}
			try {
				Thread.sleep(20);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(e);
			}
		}
		throw new AssertionError("보관본 정리가 10초 안에 신고 잠금을 기다리지 않았다");
	}

	// 글 P(버전 2)에 B는 버전 1을, A·C는 버전 2를 신고했다. A < B < C 순서다
	private record Given(long author, long postId, long a, long b, long c) {
	}

	private Given threeVersionedReports() {
		long author = author();
		long p = newPost(author);
		editPost.edit(new EditPostCommand(author, p, "CARE", "고친 제목", "고친 본문"));
		editPost.edit(new EditPostCommand(author, p, "CARE", "다시 고친 제목", "다시 고친 본문"));
		long a = report(p, author, member(MemberRole.USER), 2);
		long b = report(p, author, member(MemberRole.USER), 1);
		long c = report(p, author, member(MemberRole.USER), 2);
		return new Given(author, p, a, b, c);
	}

	private static Integer pendingCount(String body, long reportId) {
		List<Integer> counts = JsonPath.read(body, "$.items[?(@.reportId == %d)].targetPendingCount".formatted(reportId));
		assertThat(counts).as("목록에 신고 %d가 있어야 한다", reportId).hasSize(1);
		return counts.getFirst();
	}

	private static String refs(long... idAndVersion) {
		var items = new StringBuilder("[");
		for (int i = 0; i < idAndVersion.length; i += 2) {
			items.append(i == 0 ? "" : ",")
				.append("{\"reportId\":%d,\"version\":%d}".formatted(idAndVersion[i], idAndVersion[i + 1]));
		}
		return items.append("]").toString();
	}

	private ResultActions decide(Cookie admin, long reportId, String resolution, Long targetVersion, String note,
			String alsoDecide) throws Exception {
		return mvc.perform(patch(ADMIN_REPORTS + "/" + reportId).cookie(admin).contentType(MediaType.APPLICATION_JSON)
			.content("{\"resolution\":\"%s\",\"version\":0,\"targetVersion\":%s,\"note\":\"%s\",\"alsoDecide\":%s}"
				.formatted(resolution, targetVersion, note, alsoDecide)));
	}

	private Map<String, Object> row(long reportId) {
		return jdbc.queryForMap("""
				SELECT status, version, processed_by, processed_at, resolution_note FROM reports WHERE id = ?
				""", reportId);
	}

	private Map<String, Object> postRow(long postId) {
		return jdbc.queryForMap("SELECT version, hidden_at FROM posts WHERE id = ?", postId);
	}

	private long member(MemberRole role) {
		return jdbc.queryForObject("""
				INSERT INTO member (email, nickname, tag, role, created_at)
				VALUES ('same-' || gen_random_uuid() || '@example.com',
				  '묶음검사' || substr(md5(random()::text), 1, 8), '0001', ?, now())
				RETURNING id
				""", Long.class, role.name());
	}

	private Cookie session(long memberId, MemberRole role) {
		Integer authVersion = jdbc.queryForObject("SELECT auth_version FROM member WHERE id = ?", Integer.class, memberId);
		return new Cookie(AccessTokenCookie.NAME, tokens.issue(memberId, role, authVersion));
	}

	private long author() {
		long id = members.signUp(signUpTokens.command(UUID.randomUUID() + "@same.test", "Password123!", "작성자")).id();
		pets.createReadyPet(id, "콩이", "DOG", null);
		return id;
	}

	private long newPost(long author) {
		return createPost.create(new CreatePostCommand(author, "CARE", "원래 제목", "원래 본문"));
	}

	private long report(long postId, long author, long reporter, long targetVersion) {
		return jdbc.queryForObject("""
				INSERT INTO reports (target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  snapshot_title, snapshot_body, snapshot_category_code, snapshot_target_version, created_at, version)
				VALUES ('POST', ?, ?, ?, 'PENDING', 'SPAM', '원래 제목', '원래 본문', 'CARE', ?, now(), 0)
				RETURNING id
				""", Long.class, postId, author, reporter, targetVersion);
	}
}
