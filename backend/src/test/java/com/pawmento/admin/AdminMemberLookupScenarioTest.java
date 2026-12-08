package com.pawmento.admin;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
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
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 관리자 회원 기본 조회 API (docs/admin/member-lookup.md #665).
// 보관 기한 경계(31일 전 탈퇴, 동의 거절 탈퇴, 하드 삭제)는 member 포트 테스트 FindMemberForAdminTest가 확인한다
@PawmentoSpringTest
@AutoConfigureMockMvc
class AdminMemberLookupScenarioTest {
  static final String URL = "/api/v1/admin/members/lookup";
  static final String ISO_UTC = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired PetRegistrationPhotos pets;

  @Test
  @DisplayName("#665-S1 회원 ID와 닉네임·태그로 같은 회원을 찾아 문자열 ID와 기본 정보만 주고, 태그가 다르거나 없는 ID는 404다")
  void lookupByIdAndNicknameTag() throws Exception {
    long admin = admin();
    String nickname = nickname();
    long a = member(nickname, "0101");
    member(nickname, "0202");

    for (String body : new String[] {
        "{\"memberId\":\"%d\"}".formatted(a), "{\"nickname\":\"%s\",\"tag\":\"0101\"}".formatted(nickname)})
    {
      Map<String, Object> found = response(admin, body, 200);
      assertThat(found).as("body=%s", body)
          .containsOnlyKeys("memberId", "nickname", "tag", "createdAt", "status", "ownedPetCount")
          .containsEntry("memberId", String.valueOf(a)).containsEntry("nickname", nickname)
          .containsEntry("tag", "0101").containsEntry("status", "ACTIVE");
      assertThat((String) found.get("createdAt")).as("body=%s", body).matches(ISO_UTC);
    }

    lookup(admin, "{\"nickname\":\"%s\",\"tag\":\"0303\"}".formatted(nickname)).andExpect(notFound());
    lookup(admin, "{\"memberId\":\"9223372036854775806\"}").andExpect(notFound());
  }

  @Test
  @DisplayName("#665-S2 조회 방식이 하나가 아니거나 형식이 틀리면 400, JSON이 아니면 415이고, 보관 기한 안의 탈퇴 회원은 두 방식 모두 WITHDRAWN이다")
  void invalidInputAndWithdrawnMember() throws Exception {
    long admin = admin();
    for (String body : new String[] {
        "{\"nickname\":\"콩이아빠\"}", "{\"tag\":\"0101\"}",
        "{\"memberId\":\"101\",\"nickname\":\"콩이아빠\",\"tag\":\"0101\"}", "{}",
        "{\"memberId\":101}", "{\"memberId\":\"abc\"}", "{\"memberId\":\"0\"}", "{\"memberId\":\"-1\"}",
        "{\"memberId\":\"0101\"}", "{\"memberId\":\"9223372036854775808\"}",
        "{\"nickname\":\" \",\"tag\":\"0101\"}", "{\"nickname\":\"콩이아빠\",\"tag\":\"12a4\"}",
        "{\"memberId\":", "[]"})
      assertThat(response(admin, body, 400)).as("body=%s", body).containsEntry("code", "VALIDATION");
    // Long 최댓값은 형식이 맞아 조회까지 간다
    lookup(admin, "{\"memberId\":\"9223372036854775807\"}").andExpect(notFound());
    mvc.perform(post(URL).with(as(admin, "ADMIN")).contentType(MediaType.TEXT_PLAIN).content("{\"memberId\":\"1\"}"))
        .andExpect(status().isUnsupportedMediaType());

    String nickname = nickname();
    long c = member(nickname, "0101");
    // 탈퇴 API와 같은 상태로 하루 전에 탈퇴시킨다
    jdbc.update("update member set status='WITHDRAWN', withdrawn_at=?, auth_version=auth_version+1 where id=?",
        Timestamp.from(Instant.now().minus(Duration.ofDays(1))), c);
    // 닉네임 앞뒤 공백은 빼고 비교한다
    for (String body : new String[] {
        "{\"memberId\":\"%d\"}".formatted(c), "{\"nickname\":\" %s \",\"tag\":\"0101\"}".formatted(nickname)})
      assertThat(response(admin, body, 200)).as("body=%s", body)
          .containsEntry("memberId", String.valueOf(c)).containsEntry("status", "WITHDRAWN");
  }

  @Test
  @DisplayName("#665-S3 비로그인 401, 일반 회원 403, 관리자 200이고 DB 역할을 회수한 기존 관리자 세션은 403이다")
  void adminAccess() throws Exception {
    long admin = admin();
    long user = member(nickname(), "0101");
    String body = "{\"memberId\":\"%d\"}".formatted(user);

    mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
    mvc.perform(post(URL).with(as(user, "USER")).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isForbidden());
    lookup(admin, body).andExpect(status().isOk());

    jdbc.update("update member set role='USER' where id=?", admin);
    lookup(admin, body).andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("#748-S1 소유 반려동물 수는 직접 소유한 반려동물만 세고 가족으로 참여한 반려동물은 세지 않는다")
  void ownedPetCountExcludesFamilyPets() throws Exception {
    long admin = admin();
    long a = member(nickname(), "0101");
    long b = member(nickname(), "0101");
    long c = member(nickname(), "0101");
    pets.createReadyPet(a, "콩이", "DOG", null);
    pets.createReadyPet(a, "보리", "CAT", null);
    long bPet = pets.createReadyPet(b, "하루", "DOG", null).petId();
    for (long family : new long[] {a, c})
      jdbc.update("insert into pet_family_members (pet_id, member_id, joined_at) values (?, ?, now())", bPet, family);

    for (long[] expected : new long[][] {{a, 2}, {b, 1}, {c, 0}}) {
      Map<String, Object> found = response(admin, "{\"memberId\":\"%d\"}".formatted(expected[0]), 200);
      assertThat(found).as("member=%d", expected[0]).containsEntry("memberId", String.valueOf(expected[0]))
          .containsEntry("ownedPetCount", (int) expected[1]);
    }
  }

  // 반복문에서 쓴다. 실패 메시지에 어떤 본문이었는지 남긴다
  Map<String, Object> response(long admin, String body, int expectedStatus) throws Exception {
    var response = lookup(admin, body).andReturn().getResponse();
    assertThat(response.getStatus()).as("body=%s", body).isEqualTo(expectedStatus);
    return JsonPath.read(response.getContentAsString(UTF_8), "$");
  }

  ResultActions lookup(long admin, String body) throws Exception {
    return mvc.perform(post(URL).with(as(admin, "ADMIN")).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  static ResultMatcher notFound() {
    return result -> {
      status().isNotFound().match(result);
      jsonPath("$.code").value("NOT_FOUND").match(result);
    };
  }

  static RequestPostProcessor as(long member, String role) {
    return jwt().jwt(j -> j.subject("" + member).claim("role", role))
        .authorities(new SimpleGrantedAuthority("ROLE_" + role));
  }

  long admin() {
    long id = member(nickname(), "0001");
    jdbc.update("update member set role='ADMIN' where id=?", id);
    return id;
  }

  long member(String nickname, String tag) {
    long id = members.signUp(tokens.command(UUID.randomUUID() + "@admin-members.test", "Password123!", nickname)).id();
    jdbc.update("update member set nickname=?, tag=? where id=?", nickname, tag, id);
    return id;
  }

  // 다른 테스트의 회원과 닉네임·태그가 겹치지 않게 한다
  static String nickname() {
    return "조회" + UUID.randomUUID().toString().substring(0, 6);
  }
}
