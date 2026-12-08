package com.pawmento.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.GetPostForReportQuery;
import com.pawmento.community.application.port.in.GetPostForReportUseCase;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/report/post-report.md에 있다. 여기서는 길이와 유형에 따른 HTTP 응답 및 저장 결과를 확인하고,
// 공백 문자의 종류와 조합은 TextTrimTest가 확인한다.
// 테스트마다 새 회원과 새 글을 쓰고 그 글의 신고만 세므로 다른 테스트의 데이터를 지우지 않는다
@PawmentoSpringTest
@TestPropertySource(properties = "pawmento.report.snapshot-images.enabled=true")
@AutoConfigureMockMvc
class ReportScenarioTest {

	private static final String PASSWORD = "correct-password";
	private static final String POSTS = "/api/v1/posts";
	private static final String REPORTS = "/api/v1/reports";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private PetRegistrationPhotos registrationPhotos;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private CreatePostUseCase createPostUseCase;

	@Autowired
	private GetPostForReportUseCase getPostForReportUseCase;

	@Autowired
	private SaveMediaAssetPort saveMediaAssets;

	@Test
	@DisplayName("#112-S1 다른 회원의 글을 SPAM으로 신고하면 201과 reportId를 받고 PENDING 신고와 작성자 id·스냅샷이 저장된다")
	void reportPost() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMemberWithPet();
		Long postId = writePost(b, "산책 후기", "공원 한 바퀴");
		editPost(b, postId, "산책 후기", "공원 두 바퀴");

		MvcResult result = report(a, """
				{"targetType":"POST","targetId":%d,"reasonType":"SPAM"}""".formatted(postId))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.reportId").isNumber())
			.andReturn();

		Map<String, Object> row = reportRow(readLong(result, "$.reportId"));
		assertThat(row).containsEntry("target_type", "POST")
			.containsEntry("target_id", postId)
			.containsEntry("target_author_id", b.id())
			.containsEntry("reporter_id", a.id())
			.containsEntry("status", "PENDING")
			.containsEntry("reason_type", "SPAM")
			.containsEntry("snapshot_title", "산책 후기")
			.containsEntry("snapshot_body", "공원 두 바퀴")
			.containsEntry("snapshot_category_code", "LIFE")
			.containsEntry("snapshot_target_version", postVersion(postId));
		assertThat(row.get("reason_detail")).isNull();
		assertThat(row.get("snapshot_cleared_at")).isNull();
		assertThat(row.get("created_at")).isNotNull();
	}

	@Test
	@DisplayName("#498-S1 신고하면 글에 붙인 이미지 id와 순서를 스냅샷에 저장한다")
	void reportPostWithOrderedImages() throws Exception {
		Member reporter = loginAsNewMember();
		Member author = loginAsNewMemberWithPet();
		Long lowerId = readyPostImage(author);
		Long higherId = readyPostImage(author);
		Long postId = createPostUseCase.create(new CreatePostCommand(author.id(), "LIFE", "산책 후기", "공원 한 바퀴",
				List.of(higherId, lowerId)));

		Long reportId = reportId(reporter, postId, "HARMFUL");

		assertThat(snapshotAttachments(reportId)).containsExactly(
				Map.of("asset_id", higherId, "sort_order", 0),
				Map.of("asset_id", lowerId, "sort_order", 1));
	}

	@Test
	@DisplayName("#498-S2 이미지가 없는 글도 신고할 수 있고 스냅샷 이미지 행은 생기지 않는다")
	void reportPostWithoutImages() throws Exception {
		Member reporter = loginAsNewMember();
		Member author = loginAsNewMemberWithPet();
		Long postId = writePost(author, "산책 후기", "공원 한 바퀴");

		Long reportId = reportId(reporter, postId, "HARMFUL");

		assertThat(snapshotAttachments(reportId)).isEmpty();
	}

	@Test
	@DisplayName("#112-S2 접수한 뒤 글을 고쳐도 신고의 스냅샷은 그대로다")
	void snapshotStaysAfterEdit() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMemberWithPet();
		Long postId = writePost(b, "산책 후기", "공원 한 바퀴");
		Long version = postVersion(postId);
		Long reportId = reportId(a, postId, "SPAM");

		editPost(b, postId, "수정한 글", "고친 본문");

		assertThat(reportRow(reportId)).containsEntry("snapshot_title", "산책 후기")
			.containsEntry("snapshot_body", "공원 한 바퀴")
			.containsEntry("snapshot_target_version", version);
		assertThat(postVersion(postId)).isGreaterThan(version);
	}

	@Test
	@DisplayName("#112-S3 처리 대기 중 다시 신고하면 글을 고친 뒤에도 409이고, 다른 회원은 신고할 수 있다")
	void duplicatePendingReport() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMemberWithPet();
		Member c = loginAsNewMember();
		Long postId = writePost(b, "산책 후기", "공원 한 바퀴");
		reportId(a, postId, "SPAM");

		expectDuplicate(report(a, postId, "ABUSE"));
		editPost(b, postId, "수정한 글", "고친 본문");
		expectDuplicate(report(a, postId, "ABUSE"));
		assertThat(reportCount(postId, a.id())).isEqualTo(1);

		reportId(c, postId, "SPAM");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM reports WHERE target_type = 'POST' AND target_id = ? AND status = 'PENDING'",
				Integer.class, postId))
			.isEqualTo(2);
	}

	@Test
	@DisplayName("#112-S3 [이관] 신고 스키마 SQL을 다시 적용해도 저장된 신고와 인덱스가 그대로이고 처리 대기 중 재신고는 409다")
	void reapplySchema() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMemberWithPet();
		Long postId = writePost(b, "산책 후기", "공원 한 바퀴");
		Long reportId = reportId(a, postId, "SPAM");
		Map<String, Object> before = reportRow(reportId);

		jdbcTemplate.execute(
				new ClassPathResource("db/report-schema.sql").getContentAsString(StandardCharsets.UTF_8));

		assertThat(reportRow(reportId)).isEqualTo(before);
		assertThat(jdbcTemplate.queryForList("SELECT indexname FROM pg_indexes WHERE tablename = 'reports'"
				+ " AND indexname IN ('ux_reports_pending', 'ix_reports_status_id', 'ix_reports_target_reporter')",
				String.class))
			.containsExactlyInAnyOrder("ux_reports_pending", "ix_reports_status_id", "ix_reports_target_reporter");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT indexdef FROM pg_indexes WHERE tablename = 'reports' AND indexname = 'ux_reports_pending'",
				String.class))
			.startsWith("CREATE UNIQUE INDEX")
			.contains("WHERE");
		expectDuplicate(report(a, postId, "ABUSE"));
		assertThat(reportCount(postId, a.id())).isEqualTo(1);
	}

	@Test
	@DisplayName("#112-S4 기각된 신고는 글 버전이 그대로면 409이고, 글을 고친 뒤에는 새 신고로 접수된다")
	void reportAgainAfterDismissed() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMemberWithPet();
		Long postId = writePost(b, "산책 후기", "공원 한 바퀴");
		Long first = reportId(a, postId, "SPAM");
		// 기각은 DB에서 바꾼다. 처리 필드 셋이 함께 있어야 한다(#92 ck_reports_processed_fields)
		jdbcTemplate.update("""
				UPDATE reports SET status = 'DISMISSED', processed_by = 1, processed_at = now(), resolution_note = '기각'
				WHERE id = ?""", first);

		expectDuplicate(report(a, postId, "SPAM"));

		editPost(b, postId, "수정한 글", "고친 본문");
		Long second = reportId(a, postId, "ABUSE");

		assertThat(second).isGreaterThan(first);
		assertThat(reportRow(second)).containsEntry("status", "PENDING")
			.containsEntry("snapshot_title", "수정한 글")
			.containsEntry("snapshot_target_version", postVersion(postId));
		assertThat(postVersion(postId)).isGreaterThan((Long) reportRow(first).get("snapshot_target_version"));
		assertThat(reportCount(postId, a.id())).isEqualTo(2);
	}

	@Test
	@DisplayName("#112-S6 작성자가 자기 글을 신고하면 403이고 신고가 생기지 않는다")
	void ownPost() throws Exception {
		Member b = loginAsNewMemberWithPet();
		Long postId = writePost(b, "산책 후기", "공원 한 바퀴");

		report(b, postId, "SPAM").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.message").value("내 글은 신고할 수 없어요."));
		assertThat(reportCount(postId, b.id())).isZero();
	}

	@Test
	@DisplayName("#112-S7 지운 글과 없는 글은 404이고, 로그인하지 않으면 401이다")
	void missingPostAndAnonymous() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMemberWithPet();
		Long deleted = writePost(b, "지울 글", "본문");
		mockMvc.perform(delete(POSTS + "/" + deleted).cookie(b.cookie())).andExpect(status().isNoContent());

		for (long postId : new long[] {deleted, 999_999_999L}) {
			report(a, postId, "SPAM").andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.message").value("신고할 글을 찾을 수 없어요."));
		}
		assertThat(reportCount(deleted, a.id())).isZero();

		Long visible = writePost(b, "산책 후기", "본문");
		mockMvc.perform(post(REPORTS).contentType(MediaType.APPLICATION_JSON).content("""
				{"targetType":"POST","targetId":%d,"reasonType":"SPAM"}""".formatted(visible)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("#864-S8 숨긴 글에는 새 신고가 접수되지 않고 작성자가 지워도 기존 신고 기록은 남는다")
	void hiddenPostRejectsNewReportAndKeepsExistingReportAfterDeletion() throws Exception {
		Member author = loginAsNewMemberWithPet();
		Member reporter = loginAsNewMember();
		Member otherReporter = loginAsNewMember();
		Long imageId = readyPostImage(author);
		Long postId = createPostUseCase.create(new CreatePostCommand(author.id(), "LIFE", "숨길 글", "본문",
				List.of(imageId)));
		Long reportId = reportId(reporter, postId, "SPAM");
		var originalReport = reportRow(reportId);
		jdbcTemplate.update("UPDATE posts SET hidden_at = now(), version = version + 1 WHERE id = ?", postId);

		report(otherReporter, postId, "SPAM").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(reportCount(postId, otherReporter.id())).isZero();
		assertThat(getPostForReportUseCase.getAttachmentIds(new GetPostForReportQuery(postId))).isEmpty();

		mockMvc.perform(delete(POSTS + "/{postId}", postId).cookie(author.cookie()))
			.andExpect(status().isNoContent());
		assertThat(reportRow(reportId)).isEqualTo(originalReport);
		assertThat(snapshotAttachments(reportId)).containsExactly(Map.of("asset_id", imageId, "sort_order", 0));
	}

	@Test
	@DisplayName("#112-S8 기타로 신고하면 앞뒤 공백을 지운 설명이 저장된다")
	void otherWithDetail() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMemberWithPet();
		Long postId = writePost(b, "산책 후기", "본문");

		MvcResult result = report(a, """
				{"targetType":"POST","targetId":%d,"reasonType":"OTHER","reasonDetail":"  사진 속 차량 번호가 보여요  "}"""
			.formatted(postId)).andExpect(status().isCreated()).andReturn();

		assertThat(reportRow(readLong(result, "$.reportId"))).containsEntry("reason_type", "OTHER")
			.containsEntry("reason_detail", "사진 속 차량 번호가 보여요");
	}

	@Test
	@DisplayName("#112-S9 잘못된 사유는 신고 없이 400이고, 설명은 기타에서 필수이며 다른 유형에서는 선택이다")
	void validatesReportReason() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMemberWithPet();
		Long postId = writePost(b, "산책 후기", "본문");
		String target = "\"targetType\":\"POST\",\"targetId\":" + postId;

		for (String body : new String[] {"null", "{" + target + "}", "{" + target + """
				,"reasonType":"spam"}""", "{" + target + """
				,"reasonType":"UNKNOWN"}""", "{" + target + """
				,"reasonType":1}""", "{" + target + """
				,"reasonType":"OTHER"}""", "{" + target + """
				,"reasonType":"OTHER","reasonDetail":"\\uFEFF "}""", "{" + target + """
				,"reasonType":"OTHER","reasonDetail":"%s"}""".formatted("가".repeat(201)), "{" + target + """
				,"reasonType":"OTHER","reasonDetail":123}""", "{" + target + """
				,"reasonType":"OTHER","reasonDetail":true}""", "{" + target + """
				,"reasonType":"SPAM","reasonDetail":" %s "}""".formatted("가".repeat(201)), "{" + target + """
				,"reasonType":"SPAM","reasonDetail":"차량\\u0000번호"}""", "{" + target + """
				,"reasonType":"OTHER","reasonDetail":"차량\\u0000번호"}""", "{" + target + """
				,"reasonType":"OTHER","reasonDetail":"차량\\uD83D번호"}""", "{" + target + """
				,"reasonType":"OTHER","reasonDetail":"차량\\uDC36번호"}""", "{" + target + """
				,"reasonType":"OTHER","reasonDetail":"\\uDC36\\uD83D"}""", "{" + target + """
				,"reasonType":"OTHER","reasonDetail":"차량번호\\uD83D"}"""}) {
			report(a, body).andExpect(result -> assertThat(result.getResponse().getStatus())
				.as("요청 본문 %s", body).isEqualTo(400))
				.andExpect(jsonPath("$.code").value("VALIDATION"));
		}
		assertThat(reportCount(postId, a.id())).isZero();

		for (String detail : new String[] {"가", " " + "가".repeat(200) + " ", "강아지\uD83D\uDC36 사진"}) {
			Long unreportedPost = writePost(b, "산책 후기", "본문");
			MvcResult result = report(a, """
					{"targetType":"POST","targetId":%d,"reasonType":"OTHER","reasonDetail":"%s"}"""
				.formatted(unreportedPost, detail))
				.andExpect(response -> assertThat(response.getResponse().getStatus())
					.as("기타 설명 %s", detail).isEqualTo(201))
				.andReturn();
			assertThat(reportRow(readLong(result, "$.reportId"))).as("기타 설명 %s", detail)
				.containsEntry("reason_type", "OTHER")
				.containsEntry("reason_detail", detail.strip());
		}

		for (String detail : new String[] {"  광고예요  ", "   "}) {
			Long unreportedPost = writePost(b, "산책 후기", "본문");
			MvcResult result = report(a, """
					{"targetType":"POST","targetId":%d,"reasonType":"SPAM","reasonDetail":"%s"}"""
				.formatted(unreportedPost, detail))
				.andExpect(response -> assertThat(response.getResponse().getStatus())
					.as("SPAM 설명 [%s]", detail).isEqualTo(201))
				.andReturn();
			assertThat(reportRow(readLong(result, "$.reportId"))).as("SPAM 설명 [%s]", detail)
				.containsEntry("reason_type", "SPAM")
				.containsEntry("reason_detail", detail.isBlank() ? null : "광고예요");
		}
	}

	@Test
	@DisplayName("#112-S14 대상 종류가 없거나 POST가 아니거나, 대상 id가 없거나 0 이하이거나 문자열이면 400이고 신고가 생기지 않는다")
	void invalidTarget() throws Exception {
		Member a = loginAsNewMember();
		Member b = loginAsNewMemberWithPet();
		Long postId = writePost(b, "산책 후기", "본문");

		for (String type : new String[] {null, "post", "COMMENT", "UNKNOWN"}) {
			String typeField = type == null ? "" : "\"targetType\":\"" + type + "\",";
			report(a, "{" + typeField + "\"targetId\":" + postId + ",\"reasonType\":\"SPAM\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"))
				.andExpect(jsonPath("$.message").value("신고 대상을 선택해 주세요."));
		}
		for (String id : new String[] {null, "0", "-1", "\"" + postId + "\""}) {
			String idField = id == null ? "" : "\"targetId\":" + id + ",";
			report(a, "{\"targetType\":\"POST\"," + idField + "\"reasonType\":\"SPAM\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"));
		}
		assertThat(reportCount(postId, a.id())).isZero();
	}

	private void expectDuplicate(ResultActions result) throws Exception {
		result.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"))
			.andExpect(jsonPath("$.message").value("이미 신고한 게시글이에요."));
	}

	private record Member(Long id, Cookie cookie) {
	}

	private Member loginAsNewMember() throws Exception {
		String email = "report-" + UUID.randomUUID() + "@example.com";
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"%s","password":"%s","nickname":"보호자","verificationToken":"%s"}
				""".formatted(email, PASSWORD, signUpTokens.issue(email)))).andExpect(status().isCreated());
		MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"%s","password":"%s"}
				""".formatted(email, PASSWORD))).andExpect(status().isOk()).andReturn();
		Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Member(readLong(login, "$.id"), new Cookie(AccessTokenCookie.NAME, cookie.getValue()));
	}

	private Member loginAsNewMemberWithPet() throws Exception {
		Member author = loginAsNewMember();
		registrationPhotos.createReadyPet(author.id(), "콩이", "DOG", null);
		return author;
	}

	private Long writePost(Member author, String title, String body) throws Exception {
		MvcResult result = mockMvc.perform(post(POSTS).cookie(author.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"category":"LIFE","title":"%s","body":"%s"}
					""".formatted(title, body))).andExpect(status().isCreated()).andReturn();
		return readLong(result, "$.postId");
	}

	private void editPost(Member author, Long postId, String title, String body) throws Exception {
		mockMvc.perform(put(POSTS + "/" + postId).cookie(author.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"category":"LIFE","title":"%s","body":"%s"}
					""".formatted(title, body))).andExpect(status().isOk());
	}

	private ResultActions report(Member reporter, String json) throws Exception {
		return mockMvc.perform(post(REPORTS).cookie(reporter.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}

	private ResultActions report(Member reporter, long postId, String reasonType) throws Exception {
		return report(reporter, """
				{"targetType":"POST","targetId":%d,"reasonType":"%s"}""".formatted(postId, reasonType));
	}

	private Long reportId(Member reporter, Long postId, String reasonType) throws Exception {
		return readLong(report(reporter, postId, reasonType).andExpect(status().isCreated()).andReturn(),
				"$.reportId");
	}

	private Map<String, Object> reportRow(Long reportId) {
		return jdbcTemplate.queryForMap("SELECT * FROM reports WHERE id = ?", reportId);
	}

	private List<Map<String, Object>> snapshotAttachments(Long reportId) {
		return jdbcTemplate.queryForList("""
				SELECT asset_id, sort_order FROM report_snapshot_attachment
				WHERE report_id = ? ORDER BY sort_order
				""", reportId);
	}

	// 신고는 파일을 읽지 않으므로 글에 연결 가능한 이미지의 메타데이터만 준비한다.
	private Long readyPostImage(Member author) {
		Instant now = Instant.now();
		String sha = "a".repeat(64);
		var asset = MediaAsset.create(author.id(), null, "COMMUNITY_POST_ATTACHMENT", "sample.png", "image/png",
				1, UUID.randomUUID().toString(), now);
		asset.begin(now);
		asset.received(new StoredUpload(1, sha), now);
		asset.validated(new VerifiedMedia(UUID.randomUUID().toString(), "image/png", 1, sha, null, 1, 1, 1L), now);
		asset.temporaryRemoved(now);
		return saveMediaAssets.save(asset).getId();
	}

	private int reportCount(Long postId, Long reporterId) {
		return jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM reports WHERE target_type = 'POST' AND target_id = ? AND reporter_id = ?",
				Integer.class, postId, reporterId);
	}

	private Long postVersion(Long postId) {
		return jdbcTemplate.queryForObject("SELECT version FROM posts WHERE id = ?", Long.class, postId);
	}

	private static Long readLong(MvcResult result, String path) throws Exception {
		Number value = JsonPath.read(result.getResponse().getContentAsString(), path);
		return value.longValue();
	}

}
