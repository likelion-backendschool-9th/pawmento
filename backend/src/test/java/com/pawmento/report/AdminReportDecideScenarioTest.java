package com.pawmento.report;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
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
import com.pawmento.community.application.exception.PostConcurrentModificationException;
import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.EditPostCommand;
import com.pawmento.community.application.port.in.EditPostUseCase;
import com.pawmento.community.application.port.in.PurgeMemberPostsUseCase;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.report.application.exception.DuplicateReportException;
import com.pawmento.report.application.exception.ReportDecisionConflictException;
import com.pawmento.report.application.port.in.ClearReportSnapshotsUseCase;
import com.pawmento.report.application.port.in.CreateReportCommand;
import com.pawmento.report.application.port.in.CreateReportUseCase;
import com.pawmento.report.application.port.in.DecideReportCommand;
import com.pawmento.report.application.port.in.DecideReportUseCase;
import com.pawmento.report.application.port.out.FindReportDetailPort;
import com.pawmento.report.application.port.out.LoadLatestReportPort;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 관리자 신고 처리·기각 (docs/admin/report-management.md #92-S3~S10, #748-S5).
// 테스트마다 새 회원·글·신고를 만들고 그 행만 확인한다. 경합은 실제 PostgreSQL에서 별도 스레드(트랜잭션)와 barrier·훅으로 순서를 정한다
@PawmentoSpringTest
@AutoConfigureMockMvc
class AdminReportDecideScenarioTest {

	private static final String ADMIN_REPORTS = "/api/v1/admin/reports";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;
	@Autowired SignUpMemberUseCase members;
	@Autowired SignUpTokens signUpTokens;
	@Autowired PetRegistrationPhotos pets;
	@Autowired CreatePostUseCase createPost;
	@Autowired EditPostUseCase editPost;
	@Autowired CreateReportUseCase createReport;
	@Autowired DecideReportUseCase decideReport;
	// 공통 spy다. FindReportDetailPort와 LoadLatestReportPort는 같은 reportPersistenceAdapter spy다
	@Autowired FindReportDetailPort reportDetails;
	@Autowired LoadLatestReportPort latestReports;
	@Autowired LoadPostPort loadPostPort;
	@Autowired PurgeMemberPostsUseCase purgePosts;
	@Autowired ClearReportSnapshotsUseCase clearSnapshots;
	@Autowired PlatformTransactionManager transactionManager;

	private final AtomicReference<Runnable> afterNextPostLoad = new AtomicReference<>();
	private final AtomicReference<Runnable> afterNextLatestLoad = new AtomicReference<>();

	@BeforeEach
	void hooks() {
		doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			Runnable action = afterNextPostLoad.getAndSet(null);
			if (action != null) {
				action.run();
			}
			return result;
		}).when(loadPostPort).findById(any());
		doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			Runnable action = afterNextLatestLoad.getAndSet(null);
			if (action != null) {
				action.run();
			}
			return result;
		}).when(latestReports).findLatest(any(), any(), any());
	}

	@Test
	@DisplayName("#92-S3 처리하면 공개 글을 숨기고 처리자·서버 시각·메모를 저장하며, 기각과 없는 대상은 신고만 바꾸고 같은 글의 다른 신고는 PENDING이다")
	void resolvesAndDismisses() throws Exception {
		long adminId = member(MemberRole.ADMIN);
		Cookie admin = session(adminId, MemberRole.ADMIN);
		long author = author();
		long postId = newPost(author);
		long resolved = report(postId, author, member(MemberRole.USER));
		long otherOnSamePost = report(postId, author, member(MemberRole.USER));

		var body = decide(admin, resolved, "RESOLVED", 0, 0L, "  광고 글 확인  ").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RESOLVED"))
			.andExpect(jsonPath("$.version").value(1))
			.andExpect(jsonPath("$.processedBy").value(adminId))
			.andExpect(jsonPath("$.resolutionNote").value("광고 글 확인"))
			.andExpect(jsonPath("$.targetState").value("HIDDEN"))
			.andExpect(jsonPath("$.targetVersion").value(1))
			.andReturn().getResponse().getContentAsString(UTF_8);
		Map<String, Object> row = row(resolved);
		assertThat(row).containsEntry("status", "RESOLVED").containsEntry("processed_by", adminId)
			.containsEntry("resolution_note", "광고 글 확인").containsEntry("version", 1L);
		assertThat(JsonPath.<String>read(body, "$.processedAt"))
			.isEqualTo(((Timestamp) row.get("processed_at")).toInstant().toString());
		assertThat(row(otherOnSamePost)).containsEntry("status", "PENDING").containsEntry("processed_by", null);
		// 숨긴 글은 작성자가 아닌 회원(반려동물이 있어 커뮤니티를 쓸 수 있음)의 상세에서 404다(#92-S9의 처리 쪽 확인)
		mvc.perform(get("/api/v1/posts/" + postId).cookie(session(author(), MemberRole.USER)))
			.andExpect(status().isNotFound());

		// #748-S5 회원 관련 신고에도 처리 시각이 보이고 처리 전 신고는 null이다
		String reports = mvc.perform(post("/api/v1/admin/members/reports").cookie(admin)
			.contentType(MediaType.APPLICATION_JSON).content("{\"memberId\":\"%d\"}".formatted(author)))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(UTF_8);
		assertThat(JsonPath.<List<Object>>read(reports, "$.items[?(@.reportId=='%d')].processedAt".formatted(resolved)))
			.containsExactly(JsonPath.<String>read(body, "$.processedAt"));
		assertThat(JsonPath.<List<Object>>read(reports,
				"$.items[?(@.reportId=='%d')].processedAt".formatted(otherOnSamePost))).containsExactly((Object) null);

		// 기각은 targetVersion이 달라도 글을 바꾸지 않는다(#92-S10)
		long visiblePost = newPost(author);
		long dismissed = report(visiblePost, author, member(MemberRole.USER));
		decide(admin, dismissed, "DISMISSED", 0, 99L, "정상 글").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DISMISSED"))
			.andExpect(jsonPath("$.targetState").value("VISIBLE"));
		assertThat(postRow(visiblePost)).containsEntry("version", 0L).containsEntry("hidden_at", null);

		// 대상 행이 없으면 처리·기각 모두 신고만 바뀐다
		for (String resolution : new String[] {"RESOLVED", "DISMISSED"}) {
			long missing = report(9_000_000_000L + System.nanoTime() % 1_000_000, author, member(MemberRole.USER));
			decide(admin, missing, resolution, 0, null, "대상 없음").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value(resolution))
				.andExpect(jsonPath("$.targetState").value("MISSING"));
		}
	}

	@Test
	@DisplayName("#92-S4 비로그인 401, 일반 회원·역할을 회수한 관리자·신고자·글 작성자인 관리자는 403이고 신고와 글은 그대로다")
	void rejectsWithoutPermission() throws Exception {
		long author = author();
		long postId = newPost(author);
		long reporter = member(MemberRole.USER);
		long reportId = report(postId, author, reporter);
		String body = requestBody("RESOLVED", 0, 0L, "확인");

		mvc.perform(patch(ADMIN_REPORTS + "/" + reportId).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isUnauthorized());
		decide(session(member(MemberRole.USER), MemberRole.USER), reportId, body).andExpect(status().isForbidden());
		long revoked = member(MemberRole.ADMIN);
		jdbc.update("UPDATE member SET role = 'USER' WHERE id = ?", revoked);
		decide(session(revoked, MemberRole.ADMIN), reportId, body).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.message").value("관리자만 신고를 조회할 수 있어요."));
		// 신고자·작성자가 관리자가 된 경우
		for (long party : new long[] {reporter, author}) {
			jdbc.update("UPDATE member SET role = 'ADMIN' WHERE id = ?", party);
			decide(session(party, MemberRole.ADMIN), reportId, body).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"))
				.andExpect(jsonPath("$.message").value("본인이 신고했거나 본인 글에 대한 신고는 처리할 수 없어요."));
		}
		assertThat(row(reportId)).containsEntry("status", "PENDING").containsEntry("version", 0L)
			.containsEntry("processed_by", null);
		assertThat(postRow(postId)).containsEntry("hidden_at", null);
	}

	@Test
	@DisplayName("#92-S5 없는 신고는 404, 결정·버전·메모·신고 id 형식이 틀리면 400이고 메모는 정리 뒤 1~500자다")
	void rejectsMissingAndInvalidInput() throws Exception {
		Cookie admin = session(member(MemberRole.ADMIN), MemberRole.ADMIN);
		decide(admin, Long.MAX_VALUE, "RESOLVED", 0, null, "확인").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.message").value("신고를 찾을 수 없어요."));

		long author = author();
		long reportId = report(newPost(author), author, member(MemberRole.USER));
		String note501 = "가".repeat(501);
		Map<String, String> invalid = Map.ofEntries(
				Map.entry("{\"version\":0,\"note\":\"확인\"}", "resolution은 RESOLVED 또는 DISMISSED여야 해요."),
				Map.entry("{\"resolution\":\"resolved\",\"version\":0,\"note\":\"확인\"}",
						"resolution은 RESOLVED 또는 DISMISSED여야 해요."),
				Map.entry("{\"resolution\":\"RESOLVED\",\"note\":\"확인\"}", "version은 0 이상의 정수여야 해요."),
				Map.entry("{\"resolution\":\"RESOLVED\",\"version\":-1,\"note\":\"확인\"}", "version은 0 이상의 정수여야 해요."),
				Map.entry("{\"resolution\":\"RESOLVED\",\"version\":0,\"targetVersion\":-1,\"note\":\"확인\"}",
						"targetVersion은 0 이상의 정수이거나 null이어야 해요."),
				Map.entry("{\"resolution\":\"RESOLVED\",\"version\":0}", "처리 메모는 1~500자로 입력해 주세요."),
				Map.entry("{\"resolution\":\"DISMISSED\",\"version\":0,\"note\":\" \\t\\u3000 \"}",
						"처리 메모는 1~500자로 입력해 주세요."),
				Map.entry("{\"resolution\":\"DISMISSED\",\"version\":0,\"note\":\" %s \"}".formatted(note501),
						"처리 메모는 1~500자로 입력해 주세요."),
				Map.entry("{\"resolution\":\"RESOLVED\",\"version\":0,\"note\":\"a\\u0000b\"}", "메모에 쓸 수 없는 문자가 있어요."),
				Map.entry("{\"resolution\":\"RESOLVED\",\"version\":0,\"note\":\"a\\ud800b\"}", "메모에 쓸 수 없는 문자가 있어요."));
		for (var entry : invalid.entrySet()) {
			decide(admin, reportId, entry.getKey()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"))
				.andExpect(jsonPath("$.message").value(entry.getValue()));
		}
		// JSON 형식이 틀리면(문자열 버전·소수·숫자 결정) 메시지와 상관없이 400이다
		for (String body : new String[] {
				"{\"resolution\":\"RESOLVED\",\"version\":\"0\",\"note\":\"확인\"}",
				"{\"resolution\":\"RESOLVED\",\"version\":1.5,\"note\":\"확인\"}",
				"{\"resolution\":\"RESOLVED\",\"version\":0,\"targetVersion\":\"0\",\"note\":\"확인\"}",
				"{\"resolution\":1,\"version\":0,\"note\":\"확인\"}", "{\"resolution\":"}) {
			decide(admin, reportId, body).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"));
		}
		for (String id : new String[] {"0", "abc", "9223372036854775808"}) {
			mvc.perform(patch(URI.create(ADMIN_REPORTS + "/" + id)).cookie(admin).contentType(MediaType.APPLICATION_JSON)
				.content(requestBody("DISMISSED", 0, null, "확인"))).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("reportId는 양의 정수 신고 ID여야 해요."));
		}
		assertThat(row(reportId)).containsEntry("status", "PENDING").containsEntry("version", 0L);

		// 정리한 뒤 1자와 500자는 받는다
		decide(admin, reportId, "DISMISSED", 0, null, " 가 ").andExpect(status().isOk())
			.andExpect(jsonPath("$.resolutionNote").value("가"));
		long other = report(newPost(author), author, member(MemberRole.USER));
		decide(admin, other, "DISMISSED", 0, null, "나".repeat(500)).andExpect(status().isOk());
	}

	@Test
	@DisplayName("#92-S6 [동시성] 같은 버전을 읽은 두 관리자가 다른 결정을 보내면 하나만 커밋되고 다른 쪽은 409이며 먼저 커밋한 결정이 남는다")
	void concurrentDecisionsKeepFirstCommit() throws Exception {
		long author = author();
		long postId = newPost(author);
		long reportId = report(postId, author, member(MemberRole.USER));
		long a = member(MemberRole.ADMIN);
		long c = member(MemberRole.ADMIN);
		// 두 요청이 신고(version 0)를 읽은 뒤 함께 쓰러 간다. 처리 뒤 상세를 다시 읽을 때는 기다리지 않는다
		CyclicBarrier bothRead = new CyclicBarrier(2);
		ThreadLocal<Boolean> waited = ThreadLocal.withInitial(() -> false);
		doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			if (Thread.currentThread().getName().startsWith("admin-") && !waited.get()) {
				waited.set(true);
				bothRead.await(10, TimeUnit.SECONDS);
			}
			return result;
		}).when(reportDetails).find(anyLong());

		List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
		List<String> committed = Collections.synchronizedList(new ArrayList<>());
		Thread first = decideInThread("admin-a", errors, committed,
				new DecideReportCommand(reportId, a, "RESOLVED", 0L, 0L, "A의 처리", List.of()));
		Thread second = decideInThread("admin-c", errors, committed,
				new DecideReportCommand(reportId, c, "DISMISSED", 0L, 0L, "C의 기각", List.of()));
		first.join(15_000);
		second.join(15_000);

		assertThat(committed).hasSize(1);
		assertThat(errors).singleElement().isInstanceOf(ReportDecisionConflictException.class);
		Map<String, Object> row = row(reportId);
		assertThat(row).containsEntry("version", 1L);
		if (committed.getFirst().equals("RESOLVED")) {
			assertThat(row).containsEntry("status", "RESOLVED").containsEntry("processed_by", a)
				.containsEntry("resolution_note", "A의 처리");
			assertThat(postRow(postId).get("hidden_at")).isNotNull();
		}
		else {
			assertThat(row).containsEntry("status", "DISMISSED").containsEntry("processed_by", c)
				.containsEntry("resolution_note", "C의 기각");
			assertThat(postRow(postId)).containsEntry("hidden_at", null);
		}
	}

	@Test
	@DisplayName("#92-S6 [동시성] 이전 버전 기각을 읽고 기다린 재신고는 그 사이 같은 버전 신고가 접수·기각되면 409이고 같은 버전 신고는 한 건이다")
	void reReportRaceAfterDismissIsRejected() throws Exception {
		long author = author();
		long postId = newPost(author);
		long reporter = member(MemberRole.USER);
		long admin = member(MemberRole.ADMIN);
		// 회원 A의 이전 버전(0) 신고를 기각한 뒤 글이 고쳐져 버전 1이 됐다
		long old = report(postId, author, reporter);
		decideReport.decide(new DecideReportCommand(old, admin, "DISMISSED", 0L, null, "정상 글", List.of()));
		editPost.edit(new EditPostCommand(author, postId, "CARE", "고친 제목", "고친 본문"));

		afterNextLatestLoad.set(() -> inOtherThread(() -> {
			Long current = createReport.create(new CreateReportCommand(reporter, "POST", postId, "SPAM", null));
			decideReport.decide(new DecideReportCommand(current, admin, "DISMISSED", 0L, null, "다시 정상 글", List.of()));
		}));
		assertThatThrownBy(() -> createReport.create(new CreateReportCommand(reporter, "POST", postId, "SPAM", null)))
			.isInstanceOf(DuplicateReportException.class);

		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM reports WHERE target_id = ? AND reporter_id = ? AND snapshot_target_version = 1
				""", Long.class, postId, reporter)).isEqualTo(1L);
	}

	@Test
	@DisplayName("#92-S7 처리 완료 신고에 같은 요청을 다시 보내거나 다른 관리자·반대 결정으로 보내도 409이고 처음 처리가 그대로다")
	void decidedReportRejectsAnyRequest() throws Exception {
		long a = member(MemberRole.ADMIN);
		Cookie adminA = session(a, MemberRole.ADMIN);
		long author = author();
		long postId = newPost(author);
		long reportId = report(postId, author, member(MemberRole.USER));
		decide(adminA, reportId, "RESOLVED", 0, 0L, "확인 완료").andExpect(status().isOk());
		Map<String, Object> before = row(reportId);
		Map<String, Object> postBefore = postRow(postId);

		Cookie adminC = session(member(MemberRole.ADMIN), MemberRole.ADMIN);
		for (var request : List.of(
				Map.entry(adminA, requestBody("RESOLVED", 0, 0L, "확인 완료")),
				Map.entry(adminC, requestBody("RESOLVED", 0, 0L, "확인 완료")),
				Map.entry(adminA, requestBody("DISMISSED", 1, 1L, "다른 메모")))) {
			decide(request.getKey(), reportId, request.getValue()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));
		}
		assertThat(row(reportId)).isEqualTo(before);
		assertThat(postRow(postId)).isEqualTo(postBefore);
	}

	@Test
	@DisplayName("#92-S8 [동시성] 글을 읽은 작성자 수정보다 숨김과 처리가 먼저 커밋되면 수정은 409이고 숨김·원래 본문·처리 결과가 남는다")
	void authorEditAfterResolveIsRejected() throws Exception {
		long author = author();
		long postId = newPost(author);
		long reportId = report(postId, author, member(MemberRole.USER));
		long admin = member(MemberRole.ADMIN);
		afterNextPostLoad.set(() -> inOtherThread(() -> decideReport
			.decide(new DecideReportCommand(reportId, admin, "RESOLVED", 0L, 0L, "숨김 처리", List.of()))));

		assertThatThrownBy(() -> editPost.edit(new EditPostCommand(author, postId, "CARE", "늦은 제목", "늦은 본문")))
			.isInstanceOf(PostConcurrentModificationException.class);

		Map<String, Object> post = postRow(postId);
		assertThat(post.get("hidden_at")).isNotNull();
		assertThat(post).containsEntry("body", "원래 본문").containsEntry("version", 1L);
		assertThat(row(reportId)).containsEntry("status", "RESOLVED").containsEntry("processed_by", admin);
	}

	@Test
	@DisplayName("#92-S10 상세를 본 뒤 글이 고쳐지면 처리는 409이고 신고·글이 그대로이며, 새 버전으로 다시 보내면 숨겨진다")
	void editedAfterDetailRollsBack() throws Exception {
		Cookie admin = session(member(MemberRole.ADMIN), MemberRole.ADMIN);
		long author = author();
		long postId = newPost(author);
		long reportId = report(postId, author, member(MemberRole.USER));
		editPost.edit(new EditPostCommand(author, postId, "CARE", "고친 제목", "고친 본문"));

		decide(admin, reportId, "RESOLVED", 0, 0L, "숨김").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"));
		assertThat(row(reportId)).containsEntry("status", "PENDING").containsEntry("version", 0L)
			.containsEntry("processed_by", null).containsEntry("processed_at", null)
			.containsEntry("resolution_note", null);
		assertThat(postRow(postId)).containsEntry("version", 1L).containsEntry("hidden_at", null);

		decide(admin, reportId, "RESOLVED", 0, 1L, "숨김").andExpect(status().isOk())
			.andExpect(jsonPath("$.targetState").value("HIDDEN"));
		assertThat(postRow(postId).get("hidden_at")).isNotNull();
	}

	@Test
	@DisplayName("#92-S11 [동시성] 하드 삭제가 글을 지우고 신고 보관본을 비우기 전에 처리가 들어와도, 처리는 글 잠금을 기다리는 동안 신고를 잡지 않아 교착 없이 하드 삭제가 먼저 끝나고 처리는 409다")
	void decideWaitsBehindHardDeleteWithoutDeadlock() throws Exception {
		long author = author();
		long postId = newPost(author);
		long reportId = report(postId, author, member(MemberRole.USER));
		long admin = member(MemberRole.ADMIN);
		CountDownLatch postDeleted = new CountDownLatch(1);
		CountDownLatch decideWaiting = new CountDownLatch(1);
		AtomicReference<Throwable> purgeError = new AtomicReference<>();
		// 하드 삭제(MemberRecordsPurgeAdapter.deleteWrittenBy)와 같은 순서로 한 트랜잭션에서 글을 지운 뒤 신고 보관본을 비운다
		Thread purge = new Thread(() -> {
			try {
				new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					purgePosts.deleteWrittenBy(author);
					postDeleted.countDown();
					awaitLatch(decideWaiting);
					clearSnapshots.clearOfAuthor(author);
				});
			}
			catch (Throwable e) {
				purgeError.set(e);
			}
		}, "hard-delete");
		purge.start();
		assertThat(postDeleted.await(10, TimeUnit.SECONDS)).as("하드 삭제가 글을 잠그고 지워야 한다").isTrue();

		List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
		List<String> committed = Collections.synchronizedList(new ArrayList<>());
		Thread decider = decideInThread("admin-a", errors, committed,
				new DecideReportCommand(reportId, admin, "RESOLVED", 0L, 0L, "숨김 처리", List.of()));
		awaitPostUpdateBlocked();
		// 처리는 글 숨김에서 기다리는 동안 신고 행을 잠그지 않았다. 예전 순서(신고 갱신 → 숨김)면 여기서 잠금 오류가 난다
		assertThat(jdbc.queryForList("SELECT id FROM reports WHERE id = ? FOR UPDATE NOWAIT", Long.class, reportId))
			.containsExactly(reportId);
		decideWaiting.countDown();
		purge.join(15_000);
		decider.join(15_000);

		assertThat(purge.isAlive()).isFalse();
		assertThat(decider.isAlive()).isFalse();
		assertThat(purgeError.get()).as("하드 삭제는 교착 없이 커밋돼야 한다").isNull();
		assertThat(committed).isEmpty();
		assertThat(errors).singleElement().isInstanceOf(PostConcurrentModificationException.class);
		assertThat(row(reportId)).containsEntry("status", "PENDING").containsEntry("processed_at", null);
		assertThat(jdbc.queryForMap("SELECT snapshot_title, snapshot_cleared_at FROM reports WHERE id = ?", reportId))
			.containsEntry("snapshot_title", null).extractingByKey("snapshot_cleared_at").isNotNull();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM posts WHERE id = ?", Long.class, postId)).isZero();
	}

	@Test
	@DisplayName("#92-S11 처리 API가 생기기 전 DB에서 바꾼, 처리 필드가 빈 기각 신고도 하드 삭제에서 보관본을 비울 수 있다")
	void legacyDecidedReportWithoutProcessFieldsCanBeCleared() {
		long author = author();
		long postId = newPost(author);
		long reportId = report(postId, author, member(MemberRole.USER));
		jdbc.update("UPDATE reports SET status = 'DISMISSED' WHERE id = ?", reportId);

		new TransactionTemplate(transactionManager)
			.executeWithoutResult(status -> clearSnapshots.clearOfAuthor(author));

		assertThat(jdbc.queryForMap("""
				SELECT status, processed_at, snapshot_title, snapshot_cleared_at FROM reports WHERE id = ?
				""", reportId))
			.containsEntry("status", "DISMISSED").containsEntry("processed_at", null)
			.containsEntry("snapshot_title", null).extractingByKey("snapshot_cleared_at").isNotNull();
	}

	// 처리 요청이 지운 글 행의 잠금을 기다리기 시작할 때까지 본다
	private void awaitPostUpdateBlocked() throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (System.nanoTime() < deadline) {
			Integer waiting = jdbc.queryForObject("""
					SELECT count(*) FROM pg_stat_activity
					WHERE datname = current_database() AND wait_event_type = 'Lock' AND query ILIKE 'update posts%'
					""", Integer.class);
			if (waiting != null && waiting > 0) {
				return;
			}
			Thread.sleep(20);
		}
		throw new AssertionError("처리 요청이 10초 안에 글 잠금을 기다리지 않았다");
	}

	private static void awaitLatch(CountDownLatch latch) {
		try {
			if (!latch.await(10, TimeUnit.SECONDS)) {
				throw new IllegalStateException("처리 요청이 들어오지 않았다");
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	private Thread decideInThread(String name, List<Throwable> errors, List<String> committed,
			DecideReportCommand command) {
		Thread thread = new Thread(() -> {
			try {
				decideReport.decide(command);
				committed.add(command.resolution());
			}
			catch (Throwable e) {
				errors.add(e);
			}
		}, name);
		thread.start();
		return thread;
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

	private ResultActions decide(Cookie admin, long reportId, String resolution, long version, Long targetVersion,
			String note) throws Exception {
		return decide(admin, reportId, requestBody(resolution, version, targetVersion, note));
	}

	private ResultActions decide(Cookie admin, long reportId, String body) throws Exception {
		return mvc.perform(patch(ADMIN_REPORTS + "/" + reportId).cookie(admin).contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private static String requestBody(String resolution, long version, Long targetVersion, String note) {
		return "{\"resolution\":\"%s\",\"version\":%d,\"targetVersion\":%s,\"note\":\"%s\"}".formatted(resolution,
				version, targetVersion, note);
	}

	private Map<String, Object> row(long reportId) {
		return jdbc.queryForMap("""
				SELECT status, version, processed_by, processed_at, resolution_note FROM reports WHERE id = ?
				""", reportId);
	}

	private Map<String, Object> postRow(long postId) {
		return jdbc.queryForMap("SELECT version, hidden_at, body FROM posts WHERE id = ?", postId);
	}

	// 토큰 세대를 회원 행과 비교하므로(#155-S2) 실제 회원 행을 만들고 그 회원의 토큰을 쓴다
	private long member(MemberRole role) {
		return jdbc.queryForObject("""
				INSERT INTO member (email, nickname, tag, role, created_at)
				VALUES ('decide-' || gen_random_uuid() || '@example.com',
				  '처리검사' || substr(md5(random()::text), 1, 8), '0001', ?, now())
				RETURNING id
				""", Long.class, role.name());
	}

	// 토큰 세대는 그 회원 행의 auth_version과 같아야 한다
	private Cookie session(long memberId, MemberRole role) {
		Integer authVersion = jdbc.queryForObject("SELECT auth_version FROM member WHERE id = ?", Integer.class, memberId);
		return new Cookie(AccessTokenCookie.NAME, tokens.issue(memberId, role, authVersion));
	}

	// 글을 쓰려면 반려동물이 있어야 한다
	private long author() {
		long id = members.signUp(signUpTokens.command(UUID.randomUUID() + "@decide.test", "Password123!", "작성자")).id();
		pets.createReadyPet(id, "콩이", "DOG", null);
		return id;
	}

	private long newPost(long author) {
		return createPost.create(new CreatePostCommand(author, "CARE", "원래 제목", "원래 본문"));
	}

	// 접수와 같은 값으로 PENDING 신고를 만든다. 스냅샷 버전은 지금 글 버전(새 글은 0)이다
	private long report(long postId, long author, long reporter) {
		return jdbc.queryForObject("""
				INSERT INTO reports (target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  snapshot_title, snapshot_body, snapshot_category_code, snapshot_target_version, created_at, version)
				VALUES ('POST', ?, ?, ?, 'PENDING', 'SPAM', '원래 제목', '원래 본문', 'CARE',
				  COALESCE((SELECT version FROM posts WHERE id = ?), 0), now(), 0)
				RETURNING id
				""", Long.class, postId, author, reporter, postId);
	}
}
