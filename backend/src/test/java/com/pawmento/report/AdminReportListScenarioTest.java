package com.pawmento.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.util.Map;
import java.util.stream.IntStream;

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
import jakarta.servlet.ServletException;
import tools.jackson.databind.json.JsonMapper;

@PawmentoSpringTest
@AutoConfigureMockMvc
class AdminReportListScenarioTest {

	private static final String REPORTS = "/api/v1/admin/reports";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;
	@Autowired JsonMapper jsonMapper;

	@BeforeEach
	void clearReports() {
		jdbc.execute("TRUNCATE report_snapshot_attachment, reports RESTART IDENTITY");
	}

	@Test
	@DisplayName("#92-S1 실제 관리자 목록은 기본 상태로 페이지를 조회하고 빈 페이지와 만료 신고를 반환한다")
	void readsReportPagesThroughAdminRoute() throws Exception {
		jdbc.update("""
				INSERT INTO reports (id, target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  reason_detail, snapshot_title, snapshot_body, snapshot_target_version, created_at, version,
				  processed_by, processed_at, resolution_note)
				SELECT id, 'POST', 900000000 + id, 90, 100 + id,
				  CASE id WHEN 52 THEN 'RESOLVED' WHEN 53 THEN 'DISMISSED' ELSE 'PENDING' END,
				  CASE id WHEN 51 THEN 'PRIVACY' WHEN 50 THEN 'OTHER' ELSE 'SPAM' END,
				  CASE WHEN id = 50 THEN '신고 사유 상세' END, '제목', '본문', 0, '2026-11-21 00:00:00+00', 0,
				  CASE WHEN id > 51 THEN 1 END, CASE WHEN id > 51 THEN '2026-11-22 00:00:00+00'::timestamptz END,
				  CASE WHEN id > 51 THEN '처리' END
				FROM generate_series(1, 53) AS series(id)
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
		Integer[] firstPageIds = IntStream.iterate(51, id -> id - 1).limit(20).boxed().toArray(Integer[]::new);
		String createdAt = jdbc.queryForObject("SELECT created_at FROM reports WHERE id = 51", Timestamp.class)
				.toInstant().toString();
		var firstPage = mvc.perform(get(REPORTS).cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(firstPageIds)))
				.andExpect(jsonPath("$.nextCursor").isString())
				.andExpect(jsonPath("$.nextCursor").value("32"))
				.andExpect(jsonPath("$.items[0].targetType").value("POST"))
				.andExpect(jsonPath("$.items[0].targetId").value(900000051))
				.andExpect(jsonPath("$.items[0].status").value("PENDING"))
				.andExpect(jsonPath("$.items[0].reasonType").value("PRIVACY"))
				.andExpect(jsonPath("$.items[0].createdAt").value(createdAt))
				.andExpect(jsonPath("$.items[0].snapshotTitle").value("제목"))
				.andExpect(jsonPath("$.items[0].targetState").value("MISSING"))
				.andExpect(jsonPath("$.items[0].snapshotExpired").value(false))
				.andReturn();
		var pageJson = jsonMapper.readTree(firstPage.getResponse().getContentAsByteArray());
		assertThat(pageJson.properties().stream().map(Map.Entry::getKey).toList())
				.containsExactlyInAnyOrder("items", "nextCursor");
		for (var item : pageJson.get("items")) {
			assertThat(item.properties().stream().map(Map.Entry::getKey).toList())
					.as("신고 ID %s의 목록 항목 키", item.get("reportId"))
					.containsExactlyInAnyOrder("reportId", "targetType", "targetId", "status", "reasonType", "createdAt",
							"snapshotTitle", "targetState", "snapshotExpired", "targetPendingCount");
		}

		Integer[] secondPageIds = IntStream.iterate(31, id -> id - 1).limit(20).boxed().toArray(Integer[]::new);
		var secondPage = mvc.perform(get(REPORTS).queryParam("cursor", pageJson.get("nextCursor").asString()).cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(secondPageIds)))
				.andExpect(jsonPath("$.nextCursor").isString())
				.andExpect(jsonPath("$.nextCursor").value("12"))
				.andReturn();
		String lastPageCursor = jsonMapper.readTree(secondPage.getResponse().getContentAsByteArray())
				.get("nextCursor").asString();
		Integer[] lastPageIds = IntStream.iterate(11, id -> id - 1).limit(11).boxed().toArray(Integer[]::new);
		mvc.perform(get(REPORTS).queryParam("cursor", lastPageCursor).cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(lastPageIds)))
				.andExpect(jsonPath("$.nextCursor").value(nullValue()));

		mvc.perform(get(REPORTS).queryParam("cursor", "1").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items").isArray())
				.andExpect(jsonPath("$.items").isEmpty())
				.andExpect(jsonPath("$.nextCursor").value(nullValue()));

		// 커서 헤더가 적용되면 신고 ID 11 이상이 첫 페이지에서 빠진다.
		mvc.perform(get(REPORTS).header("Status", "RESOLVED").header("Size", "5").header("Cursor", "11").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(firstPageIds)))
				.andExpect(jsonPath("$.nextCursor").value("32"));

		mvc.perform(get(REPORTS).queryParam("status", "PENDING").queryParam("size", "1").queryParam("cursor", "21")
						.header("Status", "RESOLVED").header("Size", "5").header("Cursor", "100").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(20)))
				.andExpect(jsonPath("$.nextCursor").value("20"));

		Integer[] fiftyReportIds = IntStream.iterate(51, id -> id - 1).limit(50).boxed().toArray(Integer[]::new);
		mvc.perform(get(REPORTS).queryParam("size", "50").queryParam("cursor", Long.toString(Long.MAX_VALUE)).cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(fiftyReportIds)))
				.andExpect(jsonPath("$.nextCursor").isString())
				.andExpect(jsonPath("$.nextCursor").value("2"));

		mvc.perform(get(REPORTS).queryParam("status", "DISMISSED").queryParam("size", "50")
						.queryParam("cursor", "15").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items").isEmpty())
				.andExpect(jsonPath("$.nextCursor").value(nullValue()));

		mvc.perform(get(REPORTS).queryParam("status", "RESOLVED").queryParam("size", "5").queryParam("cursor", "100")
						.header("Status", "PENDING").header("Size", "20").header("Cursor", "999").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(52)))
				.andExpect(jsonPath("$.items[0].snapshotExpired").value(false))
				.andExpect(jsonPath("$.items[0].snapshotTitle").value("제목"));

		jdbc.update("""
				UPDATE reports SET snapshot_title = NULL, snapshot_body = NULL, snapshot_cleared_at = now() WHERE id = 52
				""");
		mvc.perform(get(REPORTS).queryParam("status", "RESOLVED").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].reportId").value(contains(52)))
				.andExpect(jsonPath("$.items[0].snapshotExpired").value(true))
				.andExpect(jsonPath("$.items[0].snapshotTitle").value(nullValue()));

		jdbc.update("""
				INSERT INTO reports (target_type, target_id, target_author_id, reporter_id, status, reason_type,
				  snapshot_title, snapshot_body, snapshot_target_version, created_at, version)
				VALUES ('POST', 900000054, 90, 154, 'PENDING', 'UNKNOWN', '제목', '본문', 0, now(), 0)
				""");
		assertThatThrownBy(() -> mvc.perform(get(REPORTS).cookie(admin)))
				.isInstanceOf(ServletException.class)
				.hasRootCauseInstanceOf(IllegalArgumentException.class);
	}

}
