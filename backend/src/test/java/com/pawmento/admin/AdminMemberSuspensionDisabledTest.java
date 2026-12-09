package com.pawmento.admin;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 정지 스위치가 꺼진 기본 설정 (#1017-S10). 쓰기 제한(2단계)이 배포되기 전에 정지가 접수되지 않는다
@PawmentoSpringTest
@AutoConfigureMockMvc
class AdminMemberSuspensionDisabledTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired JavaMailSender mailSender;

  @Test
  @DisplayName("#1017-S10 스위치가 꺼져 있으면 정지는 409이고 정지 행과 메일이 생기지 않는다. 이력 조회는 그대로 응답한다")
  void suspensionClosed() throws Exception {
    long admin = member();
    jdbc.update("update member set role='ADMIN' where id=?", admin);
    long a = member();

    var response = call(admin, AdminMemberSuspensionScenarioTest.SUSPEND,
        AdminMemberSuspensionScenarioTest.body(a, 7, "광고"));
    assertThat(response.get("status")).isEqualTo(409);
    assertThat(response).containsEntry("code", "CONFLICT").containsEntry("message", "이용 정지는 아직 쓸 수 없어요.");
    assertThat(jdbc.queryForObject("select count(*) from member_suspension where member_id=?", Long.class, a)).isZero();
    verify(mailSender, never()).send(any(SimpleMailMessage.class));

    var history = call(admin, AdminMemberSuspensionScenarioTest.HISTORY, "{\"memberId\":\"%d\"}".formatted(a));
    assertThat(history.get("status")).isEqualTo(200);
    assertThat(history.get("active")).isNull();
  }

  Map<String, Object> call(long admin, String url, String body) throws Exception {
    var response = mvc.perform(MockMvcRequestBuilders.post(url)
            .with(AdminMemberSuspensionScenarioTest.as(admin, "ADMIN"))
            .contentType(MediaType.APPLICATION_JSON).content(body))
        .andReturn().getResponse();
    Map<String, Object> json = JsonPath.read(response.getContentAsString(UTF_8), "$");
    json.put("status", response.getStatus());
    return json;
  }

  long member() {
    return members.signUp(tokens.command(UUID.randomUUID() + "@suspension-off.test", "Password123!",
        "정지끔" + UUID.randomUUID().toString().substring(0, 5))).id();
  }
}
