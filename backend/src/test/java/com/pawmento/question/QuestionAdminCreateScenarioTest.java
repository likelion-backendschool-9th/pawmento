package com.pawmento.question;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.TestcontainersConfiguration;
import com.pawmento.member.application.port.in.*;
import com.pawmento.question.application.exception.QuestionAdminDeniedException;
import com.pawmento.question.application.port.in.*;
import com.pawmento.question.application.port.out.SaveQuestionPort;
import com.pawmento.question.domain.exception.InvalidQuestionException;
import com.pawmento.support.SignUpTokens;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
    "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
    "pawmento.media.worker.enabled=false"
})
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
class QuestionAdminCreateScenarioTest {
  @Autowired MockMvc mvc;
  @Autowired SignUpTokens signUpTokens;
  @Autowired JdbcTemplate jdbc;
  @Autowired SignUpMemberUseCase signup;
  @Autowired LoginMemberUseCase login;
  @Autowired GetMemberUseCase members;
  @Autowired CreateAdminQuestionUseCase create;
  @Autowired PlatformTransactionManager transactions;
  @MockitoSpyBean SaveQuestionPort questionRows;
  @MockitoSpyBean java.time.Clock clock;
  final JsonMapper json = JsonMapper.builder().build();
  long admin;
  long user;
  String prefix;

  @BeforeEach
  void setup() {
    prefix = "create-test-" + UUID.randomUUID();
    admin = signup.signUp(signUpTokens.command(prefix + "@example.com", "password123", "관리 담당")).id();
    user = signup.signUp(signUpTokens.command(prefix + "-user@example.com", "password123", "회원")).id();
    jdbc.update("update member set role='ADMIN' where id=?", admin);
  }

  @AfterEach
  void cleanup() {
    reset(questionRows);
    jdbc.update("delete from question where content like ?", prefix + "%");
  }

  String body(String mode, String content) {
    return json.writeValueAsString(Map.of("mode", mode, "content", content));
  }

  ResultActions as(long actor, String role, MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.with(jwt().jwt(j -> j.subject("" + actor).claim("role", role))
        .authorities(new SimpleGrantedAuthority("ROLE_" + role))));
  }

  Map<String, Object> response(ResultActions action) throws Exception {
    return JsonPath.read(action.andReturn().getResponse().getContentAsString(), "$");
  }

  long count() {
    return jdbc.queryForObject("select count(*) from question", Long.class);
  }

  @Test
  @DisplayName("#31-S24 모드별 등록은 본문·기본값·DB 시각을 상세와 목록에 반환하고 동일 본문은 별도 ID를 부여한다")
  void createBothModes() throws Exception {
    for (String mode : new String[]{"ACTIVE", "GARDEN"}) {
      Instant before = Instant.now();
      var result = response(as(admin, "ADMIN", post("/api/v1/admin/questions")
          .contentType(MediaType.APPLICATION_JSON).content(body(mode, "  " + prefix + mode + "  ")))
          .andExpect(status().isCreated()).andExpect(jsonPath("seedKey").doesNotExist()));
      long id = ((Number) result.get("questionId")).longValue();
      assertThat(id).as("input=%s", mode).isPositive();
      assertThat(result.get("content")).as("input=%s", mode).isEqualTo(prefix + mode);
      assertThat(result.get("mode")).as("input=%s", mode).isEqualTo(mode);
      assertThat(result.get("enabled")).as("input=%s", mode).isEqualTo(true);
      assertThat(((Number) result.get("version")).longValue()).as("input=%s", mode).isZero();
      Instant created = Instant.parse((String) result.get("createdAt"));
      assertThat(created).as("input=%s", mode).isBetween(before, Instant.now());
      assertThat(result.get("updatedAt")).as("input=%s", mode).isEqualTo(result.get("createdAt"));
      assertThat(jdbc.queryForObject("select seed_key from question where id=?", String.class, id))
          .as("input=%s", mode).isNull();
      as(admin, "ADMIN", get("/api/v1/admin/questions/" + id)).andExpect(status().isOk())
          .andExpect(jsonPath("questionId").value(id)).andExpect(jsonPath("content").value(prefix + mode));
      as(admin, "ADMIN", get("/api/v1/admin/questions?q=" + prefix + "&mode=" + mode))
          .andExpect(status().isOk()).andExpect(jsonPath("totalElements").value(1))
          .andExpect(jsonPath("items[0].questionId").value(id));
    }
    doReturn(Instant.parse("2026-11-23T00:00:00.123456789Z")).when(clock).instant();
    var created = response(as(admin, "ADMIN", post("/api/v1/admin/questions")
        .contentType(MediaType.APPLICATION_JSON).content(body("ACTIVE", prefix)))
        .andExpect(status().isCreated()));
    reset(clock);
    long id = ((Number) created.get("questionId")).longValue();
    var detail = response(as(admin, "ADMIN", get("/api/v1/admin/questions/" + id))
        .andExpect(status().isOk()));
    var page = as(admin, "ADMIN", get("/api/v1/admin/questions?q=" + prefix))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].questionId").value(id))
        .andReturn().getResponse().getContentAsString();
    Map<String, Object> listed = JsonPath.read(page, "$.items[0]");
    for (String field : new String[]{"createdAt", "updatedAt"}) {
      assertThat(created.get(field)).as("input=%s (상세)", field).isEqualTo(detail.get(field));
      assertThat(created.get(field)).as("input=%s (목록)", field).isEqualTo(listed.get(field));
    }
    var persisted = jdbc.queryForObject("select created_at from question where id=?", java.sql.Timestamp.class, id);
    assertThat(Instant.parse((String) created.get("createdAt"))).isEqualTo(persisted.toInstant());

    String content = prefix + "x".repeat(300 - prefix.length());
    var first = create.create(new CreateAdminQuestionCommand(admin, "ACTIVE", content));
    var second = create.create(new CreateAdminQuestionCommand(admin, "ACTIVE", content));
    assertThat(second.questionId()).isNotEqualTo(first.questionId());
  }

  @Test
  @DisplayName("#31-S24 [경계] 본문 300자는 등록하고 301자는 웹과 입력 포트에서 거절한다")
  void duplicateAndBoundary() throws Exception {
    String content = prefix + "x".repeat(300 - prefix.length());
    var first = create.create(new CreateAdminQuestionCommand(admin, "ACTIVE", content));
    assertThat(first.content()).hasSize(300);
    long before = count();
    String tooLong = "x".repeat(301);
    as(admin, "ADMIN", post("/api/v1/admin/questions").contentType(MediaType.APPLICATION_JSON)
        .content(body("ACTIVE", tooLong)))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("VALIDATION"));
    assertThatThrownBy(() -> create.create(new CreateAdminQuestionCommand(admin, "ACTIVE", tooLong)))
        .isInstanceOf(InvalidQuestionException.class);
    assertThat(count()).isEqualTo(before);
  }

  @Test
  @DisplayName("#31-S24 웹과 입력 포트는 잘못된 모드·본문과 금지 필드를 거절하고 저장하지 않는다")
  void rejectsInvalidBodies() throws Exception {
    long before = count();
    for (String input : new String[]{"null", "[]", "{}", "{\"mode\":\"ACTIVE\"}",
        "{\"content\":\"test\"}", "{\"mode\":null,\"content\":\"test\"}",
        "{\"mode\":\"ACTIVE\",\"content\":null}", "{\"mode\":7,\"content\":\"test\"}",
        "{\"mode\":\"ACTIVE\",\"content\":7}", body("OTHER", "test"), body("active", "test"),
        body("ACTIVE", ""), body("ACTIVE", "   "), body("ACTIVE", "bad\0text")}) {
      as(admin, "ADMIN", post("/api/v1/admin/questions").contentType(MediaType.APPLICATION_JSON).content(input))
          .andExpect(result -> {
            var response = result.getResponse();
            assertThat(response.getStatus()).as("input=%s", input).isEqualTo(400);
            assertThat(JsonPath.<String>read(response.getContentAsString(), "$.code"))
                .as("input=%s", input).isEqualTo("VALIDATION");
          });
    }
    for (String field : new String[]{"enabled", "questionId", "seedKey", "version", "createdAt", "updatedAt", "memberId"}) {
      String input = "{\"mode\":\"ACTIVE\",\"content\":\"test\",\"" + field + "\":false}";
      as(admin, "ADMIN", post("/api/v1/admin/questions").contentType(MediaType.APPLICATION_JSON).content(input))
          .andExpect(result -> assertThat(result.getResponse().getStatus()).as("input=%s", input).isEqualTo(400));
    }
    for (String mode : new String[]{null, "OTHER"}) {
      assertThatThrownBy(() -> create.create(new CreateAdminQuestionCommand(admin, mode, prefix)))
          .as("input=%s", mode).isInstanceOf(InvalidQuestionException.class);
    }
    for (String content : new String[]{null, "", " ", "bad\0text"}) {
      assertThatThrownBy(() -> create.create(new CreateAdminQuestionCommand(admin, "ACTIVE", content)))
          .as("input=%s", content).isInstanceOf(InvalidQuestionException.class);
    }
    assertThat(count()).isEqualTo(before);
  }

  @Test
  @DisplayName("#31-S22/S24 [권한] 등록은 일반 회원·없는 회원과 권한이 회수된 쿠키·외부 역할 캐시를 거절한다")
  void permissions() throws Exception {
    String payload = body("ACTIVE", prefix);
    long before = count();
    mvc.perform(post("/api/v1/admin/questions").contentType(MediaType.APPLICATION_JSON).content(payload))
        .andExpect(status().isUnauthorized());
    for (long actor : new long[]{user, Long.MAX_VALUE}) {
      as(actor, actor == user ? "USER" : "ADMIN", post("/api/v1/admin/questions")
          .contentType(MediaType.APPLICATION_JSON).content(payload))
          .andExpect(result -> assertThat(result.getResponse().getStatus()).as("input=%s", actor).isEqualTo(403));
    }
    var token = login.login(new LoginMemberCommand(prefix + "@example.com", "password123")).accessToken();
    var outer = new TransactionTemplate(transactions);
    var independent = new TransactionTemplate(transactions);
    independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    outer.executeWithoutResult(ignored -> {
      assertThat(members.get(new GetMemberQuery(admin)).role()).isEqualTo("ADMIN");
      independent.executeWithoutResult(tx -> jdbc.update("update member set role='USER' where id=?", admin));
      assertThat(members.get(new GetMemberQuery(admin)).role()).isEqualTo("ADMIN");
      assertThatThrownBy(() -> create.create(new CreateAdminQuestionCommand(admin, "ACTIVE", prefix)))
          .isInstanceOf(QuestionAdminDeniedException.class);
    });
    mvc.perform(post("/api/v1/admin/questions").cookie(new jakarta.servlet.http.Cookie("ACCESS_TOKEN", token))
        .contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isForbidden());
    assertThatThrownBy(() -> create.create(new CreateAdminQuestionCommand(admin, "ACTIVE", prefix)))
        .isInstanceOf(QuestionAdminDeniedException.class);
    assertThat(count()).isEqualTo(before);
  }

  @Test
  @DisplayName("#31-S24 [장애] 저장 후 실패 시 등록 전체를 롤백한다")
  void saveRollback() {
    long before = count();
    doAnswer(invocation -> {
      invocation.callRealMethod();
      throw new IllegalStateException("after insert");
    }).when(questionRows).save(any());
    assertThatThrownBy(() -> create.create(new CreateAdminQuestionCommand(admin, "ACTIVE", prefix)))
        .isInstanceOf(IllegalStateException.class);
    assertThat(count()).isEqualTo(before);
  }
}
