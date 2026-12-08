package com.pawmento.report;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.support.PawmentoSpringTest;

import jakarta.servlet.http.Cookie;

// 관리자 회원 관련 신고 조회 API (docs/admin/member-pets-reports.md #748-R2).
// 다른 테스트의 신고를 지우지 않도록 회원을 새로 만들어 그 회원 ID로만 읽는다
@PawmentoSpringTest
@AutoConfigureMockMvc
class AdminMemberReportScenarioTest {

	private static final String URL = "/api/v1/admin/members/reports";
	private static final String LOOKUP = "/api/v1/admin/members/lookup";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;

	@Test
	@DisplayName("#748-S2 신고자이거나 대상 작성자인 신고를 ID 내림차순 커서로 주고, 관련 없는 신고와 상세 필드는 없으며, 하드 삭제된 회원 ID도 신고 행으로 읽는다")
	void listsReportsOfMember() throws Exception {
		Cookie admin = admin();
		long a = member("USER");
		long other = member("USER");
		long unrelated = member("USER");
		long r1001 = report(other, a, "PENDING", "ABUSE");
		report(other, unrelated, "PENDING", "SPAM");
		long r1003 = report(other, a, "PENDING", "ABUSE");
		long r1004 = report(a, unrelated, "RESOLVED", "SPAM");

		Map<String, Object> first = response(admin, "{\"memberId\":\"%d\",\"size\":2}".formatted(a), 200);
		assertThat(ids(first)).containsExactly(String.valueOf(r1004), String.valueOf(r1003));
		assertThat(relations(first)).containsExactly("REPORTER", "TARGET_AUTHOR");
		assertThat(first).containsEntry("nextCursor", String.valueOf(r1003));
		List<Map<String, Object>> items = JsonPath.read(first, "$.items");
		for (var item : items) {
			assertThat(item).containsOnlyKeys("reportId", "relation", "status", "reasonType", "targetType",
					"createdAt", "processedAt");
		}
		assertThat(items.get(0)).containsEntry("status", "RESOLVED").containsEntry("reasonType", "SPAM")
				.containsEntry("targetType", "POST").containsEntry("createdAt", "2026-12-05T05:00:00Z");
		// 처리된 신고는 처리 시각을, 처리 전 신고는 null을 준다 (#748-S5는 AdminReportDecideScenarioTest에서 처리 API로 확인)
		assertThat(items.get(0)).containsEntry("processedAt", "2026-12-06T01:00:00Z");
		assertThat(items.get(1)).containsEntry("processedAt", null);

		Map<String, Object> second = response(admin,
				"{\"memberId\":\"%d\",\"cursor\":\"%d\",\"size\":2}".formatted(a, r1003), 200);
		assertThat(ids(second)).containsExactly(String.valueOf(r1001));
		assertThat(relations(second)).containsExactly("TARGET_AUTHOR");
		assertThat(second).containsEntry("nextCursor", null);

		long c = member("USER");
		for (String memberId : new String[] {String.valueOf(c), "9223372036854775806"}) {
			Map<String, Object> empty = response(admin, "{\"memberId\":\"%s\"}".formatted(memberId), 200);
			assertThat(ids(empty)).as("memberId=%s", memberId).isEmpty();
			assertThat(empty).as("memberId=%s", memberId).containsEntry("nextCursor", null);
		}

		// 회원 행만 지워 하드 삭제를 흉내 낸다. 신고 행과 회원 ID는 남는다(#511 Q6·Q7)
		long d = member("USER");
		long r1005 = report(d, unrelated, "PENDING", "SPAM");
		long r1006 = report(other, d, "PENDING", "ABUSE");
		jdbc.update("DELETE FROM member WHERE id = ?", d);
		String body = "{\"memberId\":\"%d\"}".formatted(d);
		mvc.perform(post(LOOKUP).cookie(admin).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
		Map<String, Object> deleted = response(admin, body, 200);
		assertThat(ids(deleted)).containsExactly(String.valueOf(r1006), String.valueOf(r1005));
		assertThat(relations(deleted)).containsExactly("TARGET_AUTHOR", "REPORTER");

		assertThat(jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE tablename = 'reports'"
				+ " AND indexname IN ('ix_reports_reporter_id', 'ix_reports_target_author_id')", String.class))
				.containsExactlyInAnyOrder("ix_reports_reporter_id", "ix_reports_target_author_id");
	}

	@Test
	@DisplayName("#748-S3 회원 ID·커서·크기 형식이 틀리거나 JSON이 깨지면 400 VALIDATION이고 JSON이 아니면 415다")
	void invalidInput() throws Exception {
		Cookie admin = admin();
		for (String body : new String[] {
				"{}", "{\"memberId\":101}", "{\"memberId\":\"0101\"}", "{\"memberId\":\"9223372036854775808\"}",
				"{\"memberId\":null}", "{\"memberId\":\"101\",\"cursor\":\"0\"}", "{\"memberId\":\"101\",\"cursor\":5}",
				"{\"memberId\":\"101\",\"cursor\":\"9223372036854775808\"}", "{\"memberId\":\"101\",\"size\":0}",
				"{\"memberId\":\"101\",\"size\":51}", "{\"memberId\":\"101\",\"size\":\"20\"}",
				"{\"memberId\":\"101\",\"size\":2.5}", "{\"memberId\":", "[]"}) {
			assertThat(response(admin, body, 400)).as("body=%s", body).containsEntry("code", "VALIDATION");
		}
		// 경계 값은 형식이 맞아 조회까지 간다
		response(admin, "{\"memberId\":\"9223372036854775807\",\"cursor\":\"9223372036854775807\",\"size\":50}", 200);
		response(admin, "{\"memberId\":\"101\",\"size\":1}", 200);
		mvc.perform(post(URL).cookie(admin).contentType(MediaType.TEXT_PLAIN).content("{\"memberId\":\"101\"}"))
				.andExpect(status().isUnsupportedMediaType());
	}

	@Test
	@DisplayName("#748-S4 비로그인 401, 일반 회원 403, 관리자 200이고 DB 역할을 회수한 기존 관리자 세션은 403이다")
	void adminAccess() throws Exception {
		long adminId = member("ADMIN");
		Cookie admin = cookie(adminId, MemberRole.ADMIN);
		long user = member("USER");
		String body = "{\"memberId\":\"%d\"}".formatted(user);

		mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mvc.perform(post(URL).cookie(cookie(user, MemberRole.USER)).contentType(MediaType.APPLICATION_JSON)
				.content(body)).andExpect(status().isForbidden());
		list(admin, body).andExpect(status().isOk());

		jdbc.update("UPDATE member SET role = 'USER' WHERE id = ?", adminId);
		list(admin, body).andExpect(status().isForbidden());
	}

	// 반복문에서 쓴다. 실패 메시지에 어떤 본문이었는지 남긴다
	Map<String, Object> response(Cookie admin, String body, int expectedStatus) throws Exception {
		var response = list(admin, body).andReturn().getResponse();
		assertThat(response.getStatus()).as("body=%s", body).isEqualTo(expectedStatus);
		return JsonPath.read(response.getContentAsString(UTF_8), "$");
	}

	ResultActions list(Cookie admin, String body) throws Exception {
		return mvc.perform(post(URL).cookie(admin).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	static List<String> ids(Map<String, Object> page) {
		return JsonPath.read(page, "$.items[*].reportId");
	}

	static List<String> relations(Map<String, Object> page) {
		return JsonPath.read(page, "$.items[*].relation");
	}

	Cookie admin() {
		return cookie(member("ADMIN"), MemberRole.ADMIN);
	}

	// 토큰 세대를 회원 행과 비교하므로(#155-S2) 실제 회원 행을 만들고 그 회원의 토큰을 쓴다
	Cookie cookie(long memberId, MemberRole role) {
		return new Cookie(AccessTokenCookie.NAME, tokens.issue(memberId, role, 1));
	}

	long member(String role) {
		return jdbc.queryForObject("""
				INSERT INTO member (email, nickname, tag, role, created_at)
				VALUES ('member-reports-' || gen_random_uuid() || '@example.com',
				  '신고이력' || substr(md5(random()::text), 1, 6), '0001', ?, now())
				RETURNING id
				""", Long.class, role);
	}

	// 같은 회원·대상의 처리 대기 신고는 하나라 대상 ID를 매번 새로 고른다. 순서대로 넣어 ID가 커진다
	long report(long reporter, long targetAuthor, String status, String reasonType) {
		long targetId = ThreadLocalRandom.current().nextLong(1_000_000_000L, Long.MAX_VALUE);
		return jdbc.queryForObject("""
				INSERT INTO reports (target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  snapshot_title, snapshot_body, snapshot_target_version, created_at, version,
				  processed_by, processed_at, resolution_note)
				VALUES ('POST', ?, ?, ?, ?, ?, '제목', '본문', 0, '2026-12-05 05:00:00+00', 0,
				  CASE WHEN ? = 'PENDING' THEN NULL ELSE 1 END,
				  CASE WHEN ? = 'PENDING' THEN NULL ELSE '2026-12-06 01:00:00+00'::timestamptz END,
				  CASE WHEN ? = 'PENDING' THEN NULL ELSE '처리' END)
				RETURNING id
				""", Long.class, targetId, targetAuthor, reporter, status, reasonType, status, status, status);
	}
}
