package com.pawmento.question;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.member.application.port.in.*;
import com.pawmento.question.application.exception.*;
import com.pawmento.question.application.port.in.*;
import com.pawmento.question.application.port.out.UpdateQuestionPort;
import com.pawmento.question.domain.Question;
import com.pawmento.question.domain.QuestionMode;
import com.pawmento.question.domain.exception.InvalidQuestionException;
import com.pawmento.support.SignUpTokens;
import java.time.Instant;
import java.time.temporal.ChronoField;
import java.util.*;
import java.util.concurrent.*;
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
class QuestionAdminUpdateScenarioTest {
  @Autowired MockMvc mvc;
  @Autowired SignUpTokens signUpTokens;
  @Autowired JdbcTemplate jdbc;
  @Autowired SignUpMemberUseCase signup;
  @Autowired GetMemberUseCase members;
  @Autowired CreateAdminQuestionUseCase create;
  @Autowired UpdateAdminQuestionUseCase update;
  @Autowired GetAdminQuestionUseCase details;
  @Autowired PlatformTransactionManager transactions;
  @MockitoSpyBean UpdateQuestionPort updates;
  @MockitoSpyBean java.time.Clock clock;
  final JsonMapper json = JsonMapper.builder().build();
  final List<Long> questionIds = new ArrayList<>();
  long admin, user, id;
  String prefix;

  @BeforeEach
  void setup() {
    prefix = "update-test-" + UUID.randomUUID();
    admin = signup.signUp(signUpTokens.command(prefix + "@example.com", "password123", "관리 담당")).id();
    user = signup.signUp(signUpTokens.command(prefix + "-user@example.com", "password123", "회원")).id();
    jdbc.update("update member set role='ADMIN' where id=?", admin);
    id = createQuestion();
  }

  @AfterEach
  void cleanup() {
    reset(updates, clock);
    for (long questionId : questionIds) jdbc.update("delete from question where id=?", questionId);
  }

  long createQuestion() {
    long questionId = create.create(new CreateAdminQuestionCommand(admin, "ACTIVE", prefix)).questionId();
    questionIds.add(questionId);
    return questionId;
  }

  AdminQuestionResult detail(long questionId) {
    return details.get(new GetAdminQuestionQuery(admin, questionId));
  }

  AdminQuestionResult detail() { return detail(id); }

  UpdateAdminQuestionCommand command(String content, Boolean enabled, long version) {
    return new UpdateAdminQuestionCommand(admin, id, content, enabled, version);
  }

  ResultActions patchAs(long actor, String role, String pathId, String body) throws Exception {
    return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/admin/questions/" + pathId)
        .with(jwt().jwt(j -> j.subject("" + actor).claim("role", role))
            .authorities(new SimpleGrantedAuthority("ROLE_" + role)))
        .contentType(MediaType.APPLICATION_JSON).content(body));
  }

  ResultActions patch(long questionId, String body) throws Exception {
    return patchAs(admin, "ADMIN", Long.toString(questionId), body);
  }

  ResultActions patch(String body) throws Exception { return patch(id, body); }

  @Test
  @DisplayName("#31-S25 실제 변경은 불변 필드를 보존하고 버전을 올리며, 동일 값도 현재 버전을 확인한다")
  void editAndReactivate() throws Exception {
    var original = detail();
    String changed = "수정한 질문";
    patch(json.writeValueAsString(Map.of("content", "  " + changed + "  ", "version", 0)))
        .andExpect(status().isOk()).andExpect(jsonPath("content").value(changed))
        .andExpect(jsonPath("enabled").value(true)).andExpect(jsonPath("version").value(1));
    patch("{\"enabled\":false,\"version\":1}").andExpect(status().isOk())
        .andExpect(jsonPath("enabled").value(false)).andExpect(jsonPath("version").value(2));
    patch("{\"enabled\":true,\"version\":2}").andExpect(status().isOk())
        .andExpect(jsonPath("content").value(changed)).andExpect(jsonPath("version").value(3));
    var result = detail();
    assertThat(result.questionId()).isEqualTo(original.questionId());
    assertThat(result.mode()).isEqualTo(original.mode());
    assertThat(result.createdAt()).isEqualTo(original.createdAt());
    assertThat(result.updatedAt()).isAfterOrEqualTo(original.updatedAt());
    assertThat(jdbc.queryForObject("select seed_key from question where id=?", String.class, id)).isNull();

    assertCombinedUpdatePreservesSeedKey(createQuestion());
    assertNoOpChecksVersion(createQuestion());
    assertUpdateReturnsStoredPrecision(createQuestion());
  }

  void assertNoOpChecksVersion(long questionId) throws Exception {
    var before = detail(questionId);
    clearInvocations(updates);
    var same = update.update(new UpdateAdminQuestionCommand(admin, questionId, "  " + prefix + "  ", true, 0));
    assertThat(same).isEqualTo(before);
    verify(updates, never()).update(any());
    assertThat(detail(questionId)).isEqualTo(before);
    update.update(new UpdateAdminQuestionCommand(admin, questionId, null, false, 0));
    patch(questionId, "{\"enabled\":false,\"version\":0}").andExpect(status().isConflict());
    var latest = detail(questionId);
    var repeated = update.update(new UpdateAdminQuestionCommand(admin, questionId, null, false, 1));
    assertThat(repeated).isEqualTo(latest);
  }

  @Test
  @DisplayName("#31-S25 [경계] Clock이 저장된 생성 시각보다 앞서도 동일 값은 시각과 버전을 유지한다")
  void noOpBeforeStoredCreationTime() throws Exception {
    var before = detail();
    doReturn(before.createdAt().minusNanos(1)).when(clock).instant();
    patch(json.writeValueAsString(Map.of("content", " " + prefix + " ", "enabled", true, "version", 0)))
        .andExpect(status().isOk()).andExpect(jsonPath("version").value(0));
    assertThat(detail()).isEqualTo(before);
    verify(updates, never()).update(any());
    var now = Instant.parse("2026-11-20T00:00:00Z");
    var question = Question.restore(1L, QuestionMode.ACTIVE, "기존 질문", true, now, now, 0);
    assertThat(question.edit(" 기존 질문 ", true, now.minusNanos(1))).isSameAs(question);
    assertThatThrownBy(() -> question.edit(" ", true, now.minusNanos(1)))
        .isInstanceOf(InvalidQuestionException.class);
  }

  void assertCombinedUpdatePreservesSeedKey(long questionId) throws Exception {
    jdbc.update("update question set seed_key=? where id=?", prefix, questionId);
    var before = detail(questionId);
    patch(questionId, json.writeValueAsString(Map.of("content", prefix + " changed", "enabled", false, "version", 0)))
        .andExpect(status().isOk()).andExpect(jsonPath("content").value(prefix + " changed"))
        .andExpect(jsonPath("enabled").value(false)).andExpect(jsonPath("version").value(1))
        .andExpect(jsonPath("seedKey").doesNotExist());
    assertThat(jdbc.queryForObject("select seed_key from question where id=?", String.class, questionId)).isEqualTo(prefix);
    var after = detail(questionId);
    assertThat(after.createdAt()).isEqualTo(before.createdAt());
    assertThat(after.mode()).isEqualTo(before.mode());
  }

  void assertUpdateReturnsStoredPrecision(long questionId) throws Exception {
    doReturn(Instant.now().plusSeconds(1).with(ChronoField.NANO_OF_SECOND, 123456789)).when(clock).instant();
    var response = patch(questionId, "{\"enabled\":false,\"version\":0}").andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
    var actual = detail(questionId);
    assertThat(com.jayway.jsonpath.JsonPath.<String>read(response, "$.updatedAt"))
        .isEqualTo(actual.updatedAt().toString());
    assertThat(actual.updatedAt()).isEqualTo(jdbc.queryForObject(
        "select updated_at from question where id=?", java.sql.Timestamp.class, questionId).toInstant());
  }

  @Test
  @DisplayName("#31-S25 필수 버전·변경 필드·타입·null·금지 필드·본문 경계를 검사하고 원본을 보존한다")
  void invalidBodies() throws Exception {
    var before = detail();
    for (String body : new String[]{"null", "[]", "{}", "{\"version\":0}",
        "{\"enabled\":false}", "{\"enabled\":null,\"version\":0}",
        "{\"content\":null,\"version\":0}", "{\"content\":3,\"version\":0}",
        "{\"enabled\":\"false\",\"version\":0}", "{\"enabled\":0,\"version\":0}",
        "{\"enabled\":false,\"version\":null}", "{\"enabled\":false,\"version\":\"0\"}",
        "{\"enabled\":false,\"version\":0.0}", "{\"enabled\":false,\"version\":-1}",
        "{\"enabled\":false,\"version\":9223372036854775808}"}) {
      patch(body).andExpect(result -> assertThat(result.getResponse().getStatus()).as("input=%s", body).isEqualTo(400));
    }
    for (String content : new String[]{"", " ", "x".repeat(301), "bad\0text"})
      patch(json.writeValueAsString(Map.of("content", content, "version", 0)))
          .andExpect(result -> assertThat(result.getResponse().getStatus()).as("input=%s", content).isEqualTo(400));
    for (String field : new String[]{"mode", "seedKey", "questionId", "createdAt", "updatedAt", "memberId"})
      patch("{\"enabled\":false,\"version\":0,\"" + field + "\":false}")
          .andExpect(result -> assertThat(result.getResponse().getStatus()).as("input=%s", field).isEqualTo(400));
    for (String badId : new String[]{"0", "-1", "x", "9223372036854775808"})
      patchAs(admin, "ADMIN", badId, "{\"enabled\":false,\"version\":0}")
          .andExpect(result -> assertThat(result.getResponse().getStatus()).as("input=%s", badId).isEqualTo(400));
    patchAs(admin, "ADMIN", "" + Long.MAX_VALUE, "{\"enabled\":false,\"version\":0}")
        .andExpect(status().isNotFound());
    assertThat(detail()).isEqualTo(before);
    for (String value : new String[]{"", " ", "x".repeat(301), "bad\0text"})
      assertThatThrownBy(() -> update.update(command(value, null, 0)))
          .as("input=%s", value).isInstanceOf(InvalidQuestionException.class);
    for (UpdateAdminQuestionCommand value : new UpdateAdminQuestionCommand[]{command(null, null, 0),
        command(null, true, -1), new UpdateAdminQuestionCommand(admin, 0L, null, true, 0)})
      assertThatThrownBy(() -> update.update(value)).as("input=%s", value)
          .isInstanceOf(InvalidQuestionException.class);
    assertThat(detail()).isEqualTo(before);
    assertThat(update.update(command("x".repeat(300), null, 0)).content()).hasSize(300);
  }

  @Test
  @DisplayName("#31-S22/S25 [권한] 수정은 일반 회원·없는 회원·회수된 ADMIN과 외부 역할 캐시를 거절한다")
  void permissions() throws Exception {
    var before = detail();
    mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
        "/api/v1/admin/questions/" + id).contentType(MediaType.APPLICATION_JSON)
        .content("{\"enabled\":false,\"version\":0}")).andExpect(status().isUnauthorized());
    for (long actor : new long[]{user, Long.MAX_VALUE}) {
      patchAs(actor, actor == user ? "USER" : "ADMIN", "" + id,
          "{\"enabled\":false,\"version\":0}")
          .andExpect(result -> assertThat(result.getResponse().getStatus()).as("input=%s", actor).isEqualTo(403));
      assertThatThrownBy(() -> update.update(new UpdateAdminQuestionCommand(actor, id, null, true, 0)))
          .as("input=%s", actor).isInstanceOf(QuestionAdminDeniedException.class);
    }
    var outer = new TransactionTemplate(transactions);
    var independent = new TransactionTemplate(transactions);
    independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    outer.executeWithoutResult(ignored -> {
      assertThat(members.get(new GetMemberQuery(admin)).role()).isEqualTo("ADMIN");
      independent.executeWithoutResult(tx -> jdbc.update("update member set role='USER' where id=?", admin));
      assertThat(members.get(new GetMemberQuery(admin)).role()).isEqualTo("ADMIN");
      assertThatThrownBy(() -> update.update(command(null, true, 0)))
          .isInstanceOf(QuestionAdminDeniedException.class);
    });
    patchAs(admin, "ADMIN", "" + id, "{\"enabled\":false,\"version\":0}")
        .andExpect(status().isForbidden());
    assertThatThrownBy(() -> update.update(command(null, true, 0)))
        .isInstanceOf(QuestionAdminDeniedException.class);
    jdbc.update("update member set role='ADMIN' where id=?", admin);
    assertThat(detail()).isEqualTo(before);
  }

  @Test
  @DisplayName("#31-S26 PostgreSQL에서 같은 버전의 내용 수정·비활성화는 하나만 성공하고 패자는 409이며 부분 변경이 없다")
  void concurrentEdits() throws Exception {
    var barrier = new CyclicBarrier(2);
    doAnswer(call -> {
      barrier.await(10, TimeUnit.SECONDS);
      return call.callRealMethod();
    }).when(updates).update(any());
    try (var executor = Executors.newFixedThreadPool(2)) {
      var first = executor.submit(() -> attempt(command(prefix + " changed", null, 0)));
      var second = executor.submit(() -> attempt(command(null, false, 0)));
      var outcomes = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
      assertThat(outcomes.stream().filter(AdminQuestionResult.class::isInstance)).hasSize(1);
      assertThat(outcomes.stream().filter(QuestionModificationConflictException.class::isInstance)).hasSize(1);
      var winner = (AdminQuestionResult) outcomes.stream().filter(AdminQuestionResult.class::isInstance).findFirst().orElseThrow();
      assertThat(detail()).isEqualTo(winner);
      assertThat(detail().version()).isEqualTo(1);
      if (winner.enabled()) assertThat(winner.content()).isEqualTo(prefix + " changed");
      else assertThat(winner.content()).isEqualTo(prefix);
    }
  }

  Object attempt(UpdateAdminQuestionCommand command) {
    try { return update.update(command); }
    catch (QuestionModificationConflictException conflict) { return conflict; }
  }

  @Test
  @DisplayName("#31-S25 [장애] DB flush 후 실패하면 본문·활성 상태·시각·version을 모두 롤백한다")
  void rollbackAfterFlush() {
    var before = detail();
    doAnswer(call -> { call.callRealMethod(); throw new IllegalStateException("after flush"); })
        .when(updates).update(any());
    assertThatThrownBy(() -> update.update(command(prefix + " changed", false, 0)))
        .isInstanceOf(IllegalStateException.class);
    assertThat(detail()).isEqualTo(before);
  }
}
