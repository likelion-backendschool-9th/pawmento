package com.pawmento.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.sql.Timestamp;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.json.JsonMapper;

// 시나리오는 docs/admin/report-management.md의 #92-S2·S4·S5(상세 범위)에 있다.
// 테스트마다 새 회원·글·신고를 만들고 그 신고만 읽으므로 다른 테스트의 데이터를 지우지 않는다
@PawmentoSpringTest
@AutoConfigureMockMvc
class AdminReportDetailScenarioTest {

	private static final String PASSWORD = "correct-password";
	private static final String POSTS = "/api/v1/posts";
	private static final String REPORTS = "/api/v1/reports";
	private static final String ADMIN_REPORTS = "/api/v1/admin/reports";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;
	@Autowired JsonMapper jsonMapper;
	@Autowired SignUpTokens signUpTokens;
	@Autowired PetRegistrationPhotos registrationPhotos;

	@Test
	@DisplayName("#92-S2 관리자 상세는 접수 스냅샷과 수정·삭제된 글의 현재 상태·버전을 구분해 반환한다")
	void showsSnapshotBesideCurrentTarget() throws Exception {
		Member reporter = loginAsNewMember();
		Member author = loginAsNewMemberWithPet();
		Long postId = writePost(author, "산책 후기", "공원 한 바퀴");
		Long reportId = readLong(report(reporter, """
				{"targetType":"POST","targetId":%d,"reasonType":"OTHER","reasonDetail":"광고 링크가 반복돼요"}"""
			.formatted(postId)), "$.reportId");
		Long reportedVersion = postVersion(postId);
		editPost(author, postId, "산책 후기 수정", "공원 두 바퀴");
		Long editedVersion = postVersion(postId);
		assertThat(editedVersion).isGreaterThan(reportedVersion);
		String createdAt = jdbc.queryForObject("SELECT created_at FROM reports WHERE id = ?", Timestamp.class,
				reportId).toInstant().toString();
		Cookie admin = adminSession();

		MvcResult result = mvc.perform(get(ADMIN_REPORTS + "/" + reportId).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reportId").value(reportId))
			.andExpect(jsonPath("$.targetType").value("POST"))
			.andExpect(jsonPath("$.targetId").value(postId))
			.andExpect(jsonPath("$.reporterId").value(reporter.id()))
			.andExpect(jsonPath("$.authorId").value(author.id()))
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.reasonType").value("OTHER"))
			.andExpect(jsonPath("$.reasonDetail").value("광고 링크가 반복돼요"))
			.andExpect(jsonPath("$.createdAt").value(createdAt))
			.andExpect(jsonPath("$.version").value(0))
			.andExpect(jsonPath("$.snapshotExpired").value(false))
			.andExpect(jsonPath("$.snapshot.title").value("산책 후기"))
			.andExpect(jsonPath("$.snapshot.body").value("공원 한 바퀴"))
			.andExpect(jsonPath("$.snapshot.categoryCode").value("LIFE"))
			.andExpect(jsonPath("$.snapshot.targetVersion").value(reportedVersion))
			.andExpect(jsonPath("$.targetState").value("VISIBLE"))
			.andExpect(jsonPath("$.targetVersion").value(editedVersion))
			.andExpect(jsonPath("$.processedBy").value(nullValue()))
			.andExpect(jsonPath("$.processedAt").value(nullValue()))
			.andExpect(jsonPath("$.resolutionNote").value(nullValue()))
			.andReturn();
		var json = jsonMapper.readTree(result.getResponse().getContentAsByteArray());
		assertThat(json.properties().stream().map(Map.Entry::getKey).toList()).containsExactlyInAnyOrder("reportId",
				"targetType", "targetId", "reporterId", "authorId", "status", "reasonType", "reasonDetail",
				"createdAt", "version", "snapshotExpired", "snapshot", "targetState", "targetVersion", "processedBy",
				"processedAt", "resolutionNote", "samePending", "samePendingMore", "alsoDecidedCount");
		assertThat(json.get("snapshot").properties().stream().map(Map.Entry::getKey).toList())
			.containsExactlyInAnyOrder("title", "body", "categoryCode", "targetVersion", "images");

		// 작성자가 글을 지워도 상세는 열리고, 공개 상세는 404다
		mvc.perform(delete(POSTS + "/" + postId).cookie(author.cookie())).andExpect(status().isNoContent());
		mvc.perform(get(POSTS + "/" + postId).cookie(author.cookie())).andExpect(status().isNotFound());
		mvc.perform(get(ADMIN_REPORTS + "/" + reportId).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.targetState").value("DELETED"))
			.andExpect(jsonPath("$.targetVersion").value(postVersion(postId)))
			.andExpect(jsonPath("$.snapshot.title").value("산책 후기"))
			.andExpect(jsonPath("$.snapshot.body").value("공원 한 바퀴"));
	}

	@Test
	@DisplayName("#92-S2 대상 행이 없는 신고는 MISSING과 저장한 작성자 id를, 보관본을 정리한 신고는 snapshot null을 반환한다")
	void showsMissingTargetAndExpiredSnapshot() throws Exception {
		Long reportId = jdbc.queryForObject("""
				INSERT INTO reports (target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  reason_detail, snapshot_title, snapshot_body, snapshot_category_code, snapshot_target_version,
				  created_at, version, processed_by, processed_at, resolution_note)
				VALUES ('POST', 987654321987, 90, 91, 'DISMISSED', 'OTHER', '사유', '사라진 글', '본문', 'FREE', 2,
				  now(), 1, 1, now(), '기각')
				RETURNING id
				""", Long.class);
		Cookie admin = adminSession();

		mvc.perform(get(ADMIN_REPORTS + "/" + reportId).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DISMISSED"))
			.andExpect(jsonPath("$.version").value(1))
			.andExpect(jsonPath("$.authorId").value(90))
			.andExpect(jsonPath("$.reporterId").value(91))
			.andExpect(jsonPath("$.targetState").value("MISSING"))
			.andExpect(jsonPath("$.targetVersion").value(nullValue()))
			.andExpect(jsonPath("$.snapshot.title").value("사라진 글"))
			.andExpect(jsonPath("$.snapshot.categoryCode").value("FREE"))
			.andExpect(jsonPath("$.snapshot.targetVersion").value(2));

		// 처리 1년 뒤 정리 작업이 지우는 값과 같게 비운다
		jdbc.update("""
				UPDATE reports SET snapshot_title = NULL, snapshot_body = NULL, reason_detail = NULL,
				  snapshot_cleared_at = now()
				WHERE id = ?
				""", reportId);
		mvc.perform(get(ADMIN_REPORTS + "/" + reportId).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.snapshotExpired").value(true))
			.andExpect(jsonPath("$.snapshot").value(nullValue()))
			.andExpect(jsonPath("$.reasonDetail").value(nullValue()))
			.andExpect(jsonPath("$.authorId").value(90))
			.andExpect(jsonPath("$.targetState").value("MISSING"));
	}

	@Test
	@DisplayName("#92-S4 관리자 상세에서 비로그인은 401, 일반 회원과 권한을 회수한 관리자는 403이고 신고 내용을 주지 않는다")
	void rejectsNonAdmins() throws Exception {
		Long reportId = insertPendingReport();
		String detail = ADMIN_REPORTS + "/" + reportId;

		mvc.perform(get(detail)).andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
			.andExpect(jsonPath("$.snapshot").doesNotExist());
		mvc.perform(get(detail).cookie(session(createMember(MemberRole.USER), MemberRole.USER)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.snapshot").doesNotExist());

		Long adminId = createMember(MemberRole.ADMIN);
		Cookie admin = session(adminId, MemberRole.ADMIN);
		mvc.perform(get(detail).cookie(admin)).andExpect(status().isOk());

		// 토큰은 ADMIN이어도 지금 DB 역할로 다시 본다
		jdbc.update("UPDATE member SET role = 'USER' WHERE id = ?", adminId);
		mvc.perform(get(detail).cookie(admin))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.message").value("관리자만 신고를 조회할 수 있어요."))
			.andExpect(jsonPath("$.snapshot").doesNotExist());
	}

	@Test
	@DisplayName("#92-S5 없는 신고의 상세는 404 NOT_FOUND이다")
	void missingReportIsNotFound() throws Exception {
		mvc.perform(get(ADMIN_REPORTS + "/" + Long.MAX_VALUE).cookie(adminSession()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOT_FOUND"))
			.andExpect(jsonPath("$.message").value("신고를 찾을 수 없어요."));
	}

	@ParameterizedTest
	@ValueSource(strings = {"0", "-1", "abc", "1.5", "01x", "9223372036854775808", "%201"})
	@DisplayName("#92-S5 양의 Long이 아닌 신고 id는 400 VALIDATION과 안내 문구를 받는다")
	void rejectsInvalidReportId(String reportId) throws Exception {
		mvc.perform(get(URI.create(ADMIN_REPORTS + "/" + reportId)).cookie(adminSession()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("reportId는 양의 정수 신고 ID여야 해요."));
	}

	private Long insertPendingReport() {
		return jdbc.queryForObject("""
				INSERT INTO reports (target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  snapshot_title, snapshot_body, snapshot_target_version, created_at, version)
				VALUES ('POST', 987654321988, 90, 91, 'PENDING', 'SPAM', '제목', '본문', 0, now(), 0)
				RETURNING id
				""", Long.class);
	}

	private record Member(Long id, Cookie cookie) {
	}

	private Cookie adminSession() {
		return session(createMember(MemberRole.ADMIN), MemberRole.ADMIN);
	}

	// 토큰 세대를 회원 행과 비교하므로(#155-S2) 실제 회원 행을 만들고 그 회원의 토큰을 쓴다
	private Long createMember(MemberRole role) {
		return jdbc.queryForObject("""
				INSERT INTO member (email, nickname, tag, role, created_at)
				VALUES ('detail-' || gen_random_uuid() || '@example.com',
				  '상세검사' || substr(md5(random()::text), 1, 8), '0001', ?, now())
				RETURNING id
				""", Long.class, role.name());
	}

	private Cookie session(Long memberId, MemberRole role) {
		return new Cookie(AccessTokenCookie.NAME, tokens.issue(memberId, role, 1));
	}

	private Member loginAsNewMember() throws Exception {
		String email = "report-detail-" + UUID.randomUUID() + "@example.com";
		mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"%s","password":"%s","nickname":"보호자","verificationToken":"%s"}
				""".formatted(email, PASSWORD, signUpTokens.issue(email)))).andExpect(status().isCreated());
		MvcResult login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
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
		return readLong(mvc.perform(post(POSTS).cookie(author.cookie()).contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"category":"LIFE","title":"%s","body":"%s"}
					""".formatted(title, body))).andExpect(status().isCreated()).andReturn(), "$.postId");
	}

	private void editPost(Member author, Long postId, String title, String body) throws Exception {
		mvc.perform(put(POSTS + "/" + postId).cookie(author.cookie()).contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"category":"LIFE","title":"%s","body":"%s"}
					""".formatted(title, body))).andExpect(status().isOk());
	}

	private MvcResult report(Member reporter, String json) throws Exception {
		return mvc.perform(post(REPORTS).cookie(reporter.cookie()).contentType(MediaType.APPLICATION_JSON)
			.content(json)).andExpect(status().isCreated()).andReturn();
	}

	private Long postVersion(Long postId) {
		return jdbc.queryForObject("SELECT version FROM posts WHERE id = ?", Long.class, postId);
	}

	private static Long readLong(MvcResult result, String path) throws Exception {
		Number value = JsonPath.read(result.getResponse().getContentAsString(), path);
		return value.longValue();
	}

}
