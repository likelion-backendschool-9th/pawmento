package com.pawmento.question;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.pet.application.port.in.*;
import com.pawmento.question.application.exception.QuestionPersistenceUnavailableException;
import com.pawmento.question.application.port.out.QuestionProgressStorePort;
import com.pawmento.question.application.port.out.SelectQuestionPort;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.TestClock;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@PawmentoSpringTest
@AutoConfigureMockMvc
class CurrentQuestionPromptScenarioTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired PetRegistrationPhotos pets;
  @Autowired ChangePetModeUseCase modes;
  @Autowired TestClock clock;
  @MockitoBean SelectQuestionPort selection;
  @Autowired QuestionProgressStorePort store;
  private List<Map<String, Object>> originalQuestions;

  @BeforeEach
  void setup() {
    clock.setInstant(Instant.parse("2026-11-20T14:59:00Z"));
    when(selection.select(anyList())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).getFirst());
    originalQuestions = jdbc.queryForList("select id,content,enabled from question");
  }

  @AfterEach
  void restorePool() {
    for (var row : originalQuestions)
      jdbc.update(
          "update question set content=?,enabled=? where id=?",
          row.get("content"),
          row.get("enabled"),
          row.get("id"));
  }

  long pet() {
    return pets.createReadyPet(9001L, "보리", "DOG", null).petId();
  }

  String path(long pet) {
    return "/api/v1/questions/prompts/current?petId=" + pet;
  }

  ResultActions call(long member, MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.with(jwt().jwt(j -> j.subject("" + member).claim("role", "USER"))));
  }

  Map<String, Object> ensure(long pet, int expected) throws Exception {
    return JsonPath.read(
        call(9001, post(path(pet)))
            .andExpect(status().is(expected))
            .andReturn()
            .getResponse()
            .getContentAsString(),
        "$");
  }

  long promptId(Map<String, Object> response) {
    return ((Number) ((Map<?, ?>) response.get("prompt")).get("promptId")).longValue();
  }

  @Test
  @DisplayName("#31-S2/S3 GET은 저장하지 않고 최초 POST만 배정하며 다른 아이의 진행은 분리한다")
  void firstAssignment() throws Exception {
    long pet = pet(), other = pet();
    call(9001, get(path(pet)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.petId").value(pet))
        .andExpect(jsonPath("$.mode").value("ACTIVE"))
        .andExpect(jsonPath("$.prompt").hasJsonPath())
        .andExpect(jsonPath("$.prompt").value(nullValue()));
    assertThat(
            jdbc.queryForObject(
                "select count(*) from question_progress where pet_id=?", Long.class, pet))
        .isZero();
    var assigned = ensure(pet, 201);
    assertThat(assigned).containsOnlyKeys("petId", "mode", "prompt");
    Map<String, Object> prompt = JsonPath.read(assigned, "$.prompt");
    assertThat(prompt).containsOnlyKeys("promptId", "questionId", "question", "sequence", "assignedAt");
    long id = promptId(assigned);
    assertThat(ensure(pet, 200)).isEqualTo(assigned);
    call(9001, get(path(pet)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.prompt.promptId").value(id));
    assertThat(promptId(ensure(other, 201))).isNotEqualTo(id);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from diary_entries where pet_id=?", Long.class, pet))
        .isZero();
  }

  @Test
  @DisplayName("#31-S4/S10 [경계] 한국 자정·여러 날·원본 수정과 비활성화 뒤에도 미답변 질문과 시각은 유지된다")
  void keepsUnansweredPrompt() throws Exception {
    long pet = pet();
    var first = ensure(pet, 201);
    jdbc.update("update question set content='다른 문구',enabled=false");
    clock.setInstant(Instant.parse("2026-11-25T16:00:00Z"));
    assertThat(ensure(pet, 200)).isEqualTo(first);
    var read =
        call(9001, get(path(pet)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(JsonPath.<Map<String, Object>>read(read, "$")).isEqualTo(first);
    verify(selection, times(1)).select(anyList());
  }

  @Test
  @DisplayName("#31-S2/S11 모드를 바꾸면 별도로 배정하고 돌아오면 이전 진행을 이어 본다")
  void preservesModeProgress() throws Exception {
    long pet = pet();
    var active = ensure(pet, 201);
    modes.changeMode(new ChangePetModeCommand(9001L, pet, "GARDEN"));
    call(9001, get(path(pet)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mode").value("GARDEN"))
        .andExpect(jsonPath("$.prompt").isEmpty());
    var garden = ensure(pet, 201);
    assertThat(garden.get("mode")).isEqualTo("GARDEN");
    assertThat(promptId(garden)).isNotEqualTo(promptId(active));
    modes.changeMode(new ChangePetModeCommand(9001L, pet, "ACTIVE"));
    assertThat(ensure(pet, 200)).isEqualTo(active);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from question_progress where pet_id=?", Long.class, pet))
        .isEqualTo(2);
  }

  @Test
  @DisplayName("#31-S10 빈 풀은 신규 배정만 409이며 진행·질문을 쓰지 않고 반대 모드에서 뽑지 않는다")
  void emptyPool() throws Exception {
    long pet = pet();
    jdbc.update("update question set enabled=false where mode='ACTIVE'");
    call(9001, post(path(pet))).andExpect(status().isConflict());
    call(9001, get(path(pet))).andExpect(status().isOk()).andExpect(jsonPath("$.prompt").isEmpty());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from question_prompt where pet_id=?", Long.class, pet))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from question_progress where pet_id=?", Long.class, pet))
        .isZero();
  }

  @Test
  @DisplayName("#31-S3 [장애] 진행 저장 뒤 장애가 나면 새 회차와 포인터도 같은 트랜잭션으로 롤백한다")
  void rollsBackAssignment() throws Exception {
    long pet = pet();
    doAnswer(
            inv -> {
              inv.callRealMethod();
              throw new QuestionPersistenceUnavailableException(new RuntimeException("injected"));
            })
        .when(store)
        .saveProgress(any());
    call(9001, post(path(pet))).andExpect(status().isServiceUnavailable());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from question_prompt where pet_id=?", Long.class, pet))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from question_progress where pet_id=?", Long.class, pet))
        .isZero();
  }
}
