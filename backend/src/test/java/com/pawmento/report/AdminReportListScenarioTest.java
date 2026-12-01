package com.pawmento.report;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminReportListScenarioTest {

	private static final String REPORTS = "/api/v1/admin/reports";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;

	@BeforeEach
	void clearReports() {
		jdbc.execute("TRUNCATE reports RESTART IDENTITY");
	}

	@Test
	@DisplayName("#92-S1 실제 관리자 목록은 기본 상태로 페이지를 조회하고 빈 페이지와 만료 신고를 반환한다")
	void readsReportPagesThroughAdminRoute() throws Exception {
		jdbc.update("""
				INSERT INTO reports (id, target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  snapshot_title, snapshot_body, snapshot_target_version, snapshot_cleared_at, created_at, version)
				SELECT id, 'POST', id, 90, 100 + id,
				  CASE id WHEN 22 THEN 'RESOLVED' WHEN 23 THEN 'DISMISSED' ELSE 'PENDING' END,
				  'SPAM', CASE WHEN id <> 22 THEN '제목' END, CASE WHEN id <> 22 THEN '본문' END,
				  0, CASE WHEN id = 22 THEN now() END, now(), 0
				FROM generate_series(1, 23) AS series(id)
				""");
		// IDENTITY가 직접 넣은 신고 ID 뒤에서 시작하도록 맞춘다.
		jdbc.queryForObject("SELECT setval(pg_get_serial_sequence('reports', 'id'), 1000)", Long.class);

		// 토큰 세대를 회원 행과 비교하므로(#155-S2) 실제 관리자 행을 만들고 그 회원의 토큰을 쓴다
		Long adminId = jdbc.queryForObject("""
				INSERT INTO member (email, nickname, tag, role, created_at)
				VALUES ('admin-' || gen_random_uuid() || '@example.com', '관리자' || substr(md5(random()::text), 1, 6), '0001', 'ADMIN', now())
				RETURNING id
				""", Long.class);
		var admin = new Cookie(AccessTokenCookie.NAME, tokens.issue(adminId, MemberRole.ADMIN, 1));
		Integer[] firstPageIds = IntStream.iterate(21, id -> id - 1).limit(20).boxed().toArray(Integer[]::new);
		mvc.perform(get(REPORTS).cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(firstPageIds)))
				.andExpect(jsonPath("$.nextCursor").value("2"));

		mvc.perform(get(REPORTS).queryParam("cursor", "2").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(1)))
				.andExpect(jsonPath("$.nextCursor").value(nullValue()));

		mvc.perform(get(REPORTS).queryParam("cursor", "1").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items").isEmpty())
				.andExpect(jsonPath("$.nextCursor").value(nullValue()));

		mvc.perform(get(REPORTS).queryParam("status", "RESOLVED").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(22)))
				.andExpect(jsonPath("$.items[0].snapshotExpired").value(true))
				.andExpect(jsonPath("$.items[0].snapshotTitle").value(nullValue()));
	}

}
