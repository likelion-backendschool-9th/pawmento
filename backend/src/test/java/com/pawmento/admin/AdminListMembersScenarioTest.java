package com.pawmento.admin;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 관리자 전체 회원 목록 API (docs/admin/member-pets-reports.md #748-R4).
// 보관 기한 경계(정확히 30일 전, 동의 거절 탈퇴)와 hasMore 경계는 member 포트 테스트 RetainedMembersQueryTest·ListMembersForAdminTest가 본다.
// 테스트 DB를 다른 테스트와 같이 쓰고, 회원 ID를 직접 정해 넣는 테스트(DiaryFixtures의 9001·9002 등)도 있어 이 테스트의 회원이
// 가장 최근 가입이라고 기댈 수 없다. 그래서 순서는 이 테스트가 만든 마지막 ID 바로 뒤의 커서부터 보고, 커서 없는 첫 페이지와
// 마지막 페이지는 끝까지 넘겨 확인한다
@PawmentoSpringTest
@AutoConfigureMockMvc
class AdminListMembersScenarioTest {
  static final String URL = "/api/v1/admin/members/list";
  static final String ISO_UTC = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;

  @Test
  @DisplayName("#748-S8 보관 대상 회원을 최근 가입 순으로 커서 페이지만큼 주고, 보관 기한이 지난 탈퇴와 하드 삭제된 회원은 빠지며, 항목은 기본 조회와 같은 필드만 문자열 ID로 준다")
  void listsRetainedMembersNewestFirst() throws Exception {
    long admin = admin();
    long m101 = member();
    long m102 = member();
    long m103 = member();
    long m104 = member();
    long m105 = member();
    long m106 = hardDeletedMember();
    withdrawDaysAgo(m104, 10);
    // 하드 삭제 작업이 돌기 전이라 행은 남아 있다
    withdrawDaysAgo(m105, 31);

    Map<String, Object> first = response(admin, "{\"cursor\":\"%d\",\"size\":2}".formatted(m106 + 1), 200);
    assertThat(ids(first)).containsExactly(id(m104), id(m103));
    assertThat(first.get("nextCursor")).isEqualTo(id(m103));
    List<Map<String, Object>> items = items(first);
    assertThat(items.get(0)).containsOnlyKeys("memberId", "nickname", "tag", "createdAt", "status")
        .containsEntry("status", "WITHDRAWN");
    assertThat(items.get(1)).containsEntry("status", "ACTIVE").containsEntry("tag", "0101");
    assertThat((String) items.get(1).get("createdAt")).matches(ISO_UTC);

    Map<String, Object> second = response(admin, "{\"cursor\":\"%d\",\"size\":2}".formatted(m103), 200);
    assertThat(ids(second)).containsExactly(id(m102), id(m101));
    // 관리자와 다른 테스트의 회원이 더 앞에 있어 다음이 있다
    assertThat(second.get("nextCursor")).isEqualTo(id(m101));

    // 커서 없이 읽으면 가장 큰 ID부터 최대 20명이다
    Map<String, Object> defaults = response(admin, "{}", 200);
    assertThat(ids(defaults)).hasSizeLessThanOrEqualTo(20)
        .isSortedAccordingTo((a, b) -> Long.compare(Long.parseLong(b), Long.parseLong(a)));
    assertThat(jdbc.queryForObject("select max(id) from member where status <> 'WITHDRAWN'", Long.class))
        .as("탈퇴하지 않은 가장 큰 ID가 첫 페이지에 있다").satisfies(max -> assertThat(ids(defaults)).contains(id(max)));
    assertThat(ids(response(admin, "{\"cursor\":null,\"size\":null}", 200))).as("명시적 null은 생략과 같다")
        .isEqualTo(ids(defaults));

    // 끝까지 넘기면 마지막 페이지의 nextCursor는 null이고, 넘기는 동안 빠진 회원은 나오지 않는다.
    // 뒤에 더 없으면 그 페이지에서 null이므로, 빈 페이지까지 가서야 끝나지 않는다
    List<String> seen = new ArrayList<>(ids(defaults));
    Map<String, Object> last = defaults;
    while (last.get("nextCursor") != null) {
      last = response(admin, "{\"cursor\":\"%s\",\"size\":50}".formatted(last.get("nextCursor")), 200);
      seen.addAll(ids(last));
    }
    assertThat(items(last)).as("마지막 페이지는 비어 있지 않다").isNotEmpty();
    assertThat(seen).contains(id(admin), id(m101), id(m102), id(m103), id(m104)).doesNotContain(id(m105), id(m106))
        .doesNotHaveDuplicates();

    Map<String, Object> empty = response(admin, "{\"cursor\":\"1\"}", 200);
    assertThat(items(empty)).isEmpty();
    assertThat(empty).containsEntry("nextCursor", null);
  }

  @Test
  @DisplayName("#748-S8 커서가 양의 십진 문자열이 아니거나 size가 1~50 정수가 아니거나 JSON이 깨지면 400 VALIDATION이고, JSON이 아니면 415다")
  void invalidInput() throws Exception {
    long admin = admin();
    for (String body : new String[] {
        "{\"cursor\":\"0\"}", "{\"cursor\":5}", "{\"cursor\":\"-1\"}", "{\"cursor\":\"abc\"}", "{\"cursor\":\"0101\"}",
        "{\"cursor\":\"9223372036854775808\"}", "{\"size\":0}", "{\"size\":51}", "{\"size\":\"20\"}",
        "{\"size\":1.5}", "{\"size\":", "[]"})
      assertThat(response(admin, body, 400)).as("body=%s", body).containsEntry("code", "VALIDATION");
    // Long 최댓값 커서와 size 경계는 형식이 맞는다
    for (String body : new String[] {"{\"cursor\":\"9223372036854775807\",\"size\":1}", "{\"size\":50}"})
      response(admin, body, 200);
    mvc.perform(post(URL).with(as(admin, "ADMIN")).contentType(MediaType.TEXT_PLAIN).content("{}"))
        .andExpect(status().isUnsupportedMediaType());
  }

  @Test
  @DisplayName("#748-S8 비로그인 401, 일반 회원 403, 관리자 200이고 DB 역할을 회수한 기존 관리자 세션은 403이다")
  void adminAccess() throws Exception {
    long admin = admin();
    long user = member();

    mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    mvc.perform(post(URL).with(as(user, "USER")).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isForbidden());
    list(admin, "{}").andExpect(status().isOk());

    jdbc.update("update member set role='USER' where id=?", admin);
    list(admin, "{}").andExpect(status().isForbidden());
  }

  Map<String, Object> response(long admin, String body, int expectedStatus) throws Exception {
    var response = list(admin, body).andReturn().getResponse();
    assertThat(response.getStatus()).as("body=%s", body).isEqualTo(expectedStatus);
    return JsonPath.read(response.getContentAsString(UTF_8), "$");
  }

  ResultActions list(long admin, String body) throws Exception {
    return mvc.perform(post(URL).with(as(admin, "ADMIN")).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  @SuppressWarnings("unchecked")
  static List<Map<String, Object>> items(Map<String, Object> page) {
    return (List<Map<String, Object>>) page.get("items");
  }

  // memberId가 JSON 문자열인지도 함께 본다
  static List<String> ids(Map<String, Object> page) {
    return items(page).stream().map(item -> (String) item.get("memberId")).toList();
  }

  static String id(long memberId) {
    return String.valueOf(memberId);
  }

  static RequestPostProcessor as(long member, String role) {
    return jwt().jwt(j -> j.subject("" + member).claim("role", role))
        .authorities(new SimpleGrantedAuthority("ROLE_" + role));
  }

  long admin() {
    long id = member();
    jdbc.update("update member set role='ADMIN' where id=?", id);
    return id;
  }

  long member() {
    long id = members.signUp(tokens.command(UUID.randomUUID() + "@admin-list.test", "Password123!",
        "목록" + UUID.randomUUID().toString().substring(0, 6))).id();
    jdbc.update("update member set tag='0101' where id=?", id);
    return id;
  }

  // 탈퇴 API와 같은 상태로 만든다
  void withdrawDaysAgo(long memberId, int days) {
    jdbc.update("update member set status='WITHDRAWN', withdrawn_at=?, auth_version=auth_version+1 where id=?",
        Timestamp.from(Instant.now().minus(Duration.ofDays(days))), memberId);
  }

  // 하드 삭제 뒤처럼 회원 행이 없다. 가입 절차 없이 회원 행만 넣어 가리키는 기록이 없게 한 뒤 지운다
  long hardDeletedMember() {
    Long id = jdbc.queryForObject("""
        insert into member (email, nickname, tag, role, created_at) values (?, ?, '0101', 'USER', now()) returning id
        """, Long.class, UUID.randomUUID() + "@admin-list.test", "삭제" + UUID.randomUUID().toString().substring(0, 6));
    jdbc.update("delete from member where id=?", id);
    return id;
  }
}
