package com.pawmento.report;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.support.PawmentoSpringTest;

import jakarta.servlet.http.Cookie;

@PawmentoSpringTest
@AutoConfigureMockMvc
class AdminReportSummaryScenarioTest {

	private static final String REPORTS = "/api/v1/admin/reports";
	private static final String SUMMARY = REPORTS + "/summary";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;

	@BeforeEach
	void clearReports() {
		jdbc.execute("TRUNCATE report_snapshot_attachment, reports RESTART IDENTITY");
	}

	@Test
	@DisplayName("#645-S14 목록이 한 건이어도 대기 신고 전체를 집계하고 미분류와 0건을 구분한다")
	void summarizesAllReportsIndependentlyOfListPage() throws Exception {
		// 대기 3건, 완료 1건, 기각 0건, 현재 계약에서 해석할 수 없는 상태 1건.
		jdbc.update("""
				INSERT INTO reports (target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  snapshot_target_version, created_at, version, processed_by, processed_at, resolution_note)
				SELECT 'POST', 900000000 + n, 90, 100 + n,
				  CASE n WHEN 4 THEN 'RESOLVED' WHEN 5 THEN 'LEGACY' ELSE 'PENDING' END,
				  'SPAM', 0, now(), 0,
				  CASE n WHEN 4 THEN 1 END, CASE n WHEN 4 THEN now() END, CASE n WHEN 4 THEN '처리' END
				FROM generate_series(1, 5) AS input(n)
				""");
		var admin = createSession(MemberRole.ADMIN);

		mvc.perform(get(REPORTS).queryParam("size", "1").queryParam("cursor", "3").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].reportId").value(2))
				.andExpect(jsonPath("$.nextCursor").value("2"));
		mvc.perform(get(SUMMARY).cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pending").value(3))
				.andExpect(jsonPath("$.resolved").value(1))
				.andExpect(jsonPath("$.dismissed").value(0))
				.andExpect(jsonPath("$.unclassified").value(1))
				.andExpect(jsonPath("$.total").value(5))
				.andExpect(jsonPath("$.items").doesNotExist())
				.andExpect(jsonPath("$.nextCursor").doesNotExist());
	}

	@Test
	@DisplayName("#645-S6 관리자 집계에서 비로그인과 일반 회원을 거절하고 권한을 회수한 쿠키를 다시 확인한다")
	void checksTheCurrentMemberRoleOnEachRequest() throws Exception {
		mvc.perform(get(SUMMARY)).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mvc.perform(get(SUMMARY).cookie(createSession(MemberRole.USER))).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		Long adminId = createMember(MemberRole.ADMIN);
		var admin = session(adminId, MemberRole.ADMIN);
		mvc.perform(get(SUMMARY).cookie(admin)).andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(0))
				.andExpect(jsonPath("$.pending").value(0))
				.andExpect(jsonPath("$.unclassified").value(0));

		jdbc.update("UPDATE member SET role = 'USER' WHERE id = ?", adminId);
		mvc.perform(get(SUMMARY).cookie(admin)).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"))
				.andExpect(jsonPath("$.total").doesNotExist());
	}

	private Cookie createSession(MemberRole role) {
		return session(createMember(role), role);
	}

	private Long createMember(MemberRole role) {
		return jdbc.queryForObject("""
				INSERT INTO member (email, nickname, tag, role, created_at)
				VALUES ('summary-' || gen_random_uuid() || '@example.com',
				  '집계검사' || substr(md5(random()::text), 1, 8), '0001', ?, now())
				RETURNING id
				""", Long.class, role.name());
	}

	private Cookie session(Long memberId, MemberRole role) {
		return new Cookie(AccessTokenCookie.NAME, tokens.issue(memberId, role, 1));
	}

}
