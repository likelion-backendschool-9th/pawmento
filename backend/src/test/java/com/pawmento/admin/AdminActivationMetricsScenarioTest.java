package com.pawmento.admin;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.DeleteDiaryEntryCommand;
import com.pawmento.diary.application.port.in.DeleteDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.GetDiaryEntryResult;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.pet.application.port.in.ChangePetModeCommand;
import com.pawmento.pet.application.port.in.ChangePetModeUseCase;
import com.pawmento.question.application.port.in.CreateQuestionAnswerCommand;
import com.pawmento.question.application.port.in.CreateQuestionAnswerUseCase;
import com.pawmento.question.application.port.in.DeleteQuestionAnswerCommand;
import com.pawmento.question.application.port.in.DeleteQuestionAnswerUseCase;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptCommand;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptUseCase;
import com.pawmento.question.application.port.in.QuestionAnswerResult;
import com.pawmento.question.application.port.out.LoadQuestionAnswerAuthorsPort;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import com.pawmento.support.TestClock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 관리자 가입·첫 기록 일별 집계 API (docs/admin/activation-metrics.md #751).
// 다른 테스트의 기록과 겹치지 않도록 다른 테스트가 쓰지 않는 연도의 날짜로 기록을 만든다
@PawmentoSpringTest
@AutoConfigureMockMvc
class AdminActivationMetricsScenarioTest {
  static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
  static final String URL = "/api/v1/admin/metrics/activation";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired PetRegistrationPhotos pets;
  @Autowired CreateDiaryEntryUseCase diaries;
  @Autowired DeleteDiaryEntryUseCase diaryDeletes;
  @Autowired ChangePetModeUseCase modes;
  @Autowired EnsureCurrentQuestionPromptUseCase prompts;
  @Autowired CreateQuestionAnswerUseCase answers;
  @Autowired DeleteQuestionAnswerUseCase answerDeletes;
  @Autowired TestClock clock;
  // 공통 테스트 설정이 QuestionAnswerStorePort로 spy한 질문 답변 저장 어댑터와 같은 빈이다
  @Autowired LoadQuestionAnswerAuthorsPort questionAuthors;

  @AfterEach
  void resetClock() {
    clock.reset();
  }

  @Test
  @DisplayName("#751-S1 [경계] 가입 완료 시각을 한국 시간 완료일로 묶어 23:59와 00:01을 다른 날에 세고, 판별할 수 없는 회원과 종료일 다음 날 자정 가입은 빼며 빈 날짜는 0이다")
  void signupsByKoreanCompletionDate() throws Exception {
    clock.setInstant(kst(2039, 12, 1, 9));
    long admin = admin();
    memberAt("4일 23:59", kst(2039, 12, 4, 23, 59));
    memberAt("5일 00:01", kst(2039, 12, 5, 0, 1));
    long unknown = memberAt("판별 불가", kst(2039, 12, 5, 10, 0));
    // 이 값이 생기기 전 회원 중 가입 당시 동의 조건을 알 수 없는 회원은 member가 UNKNOWN으로 두고 집계에서 뺀다 (#815)
    jdbc.update("update member set signup_completion='UNKNOWN', signup_completed_at=null where id=?", unknown);
    memberAt("7일 00:00", kst(2039, 12, 7, 0, 0));

    activation(admin, "2039-12-04", "2039-12-06").andExpect(status().isOk())
        .andExpect(content().json(signups("2039-12-04", 1, 1, 0), true));
  }

  @Test
  @DisplayName("#751-S2 일기와 질문 답변 중 더 이른 첫 기록을 작성자마다 한 번 세고, 하드 삭제하면 남은 기록으로 다시 센다")
  void firstRecordAcrossDomains() throws Exception {
    clock.setInstant(kst(2037, 11, 30, 9));
    long admin = admin();
    long a = member("A"), b = member("B");
    long petA = pet(a), petB = pet(b);
    diaryAt(a, petA, kst(2037, 12, 3, 10));
    answerAt(a, petA, kst(2037, 12, 4, 10));
    var answer = answerAt(b, petB, kst(2037, 12, 5, 10));
    var diary = diaryAt(b, petB, kst(2037, 12, 6, 10));

    activation(admin, "2037-12-04", "2037-12-06").andExpect(status().isOk())
        .andExpect(content().json(firstRecords("2037-12-04", 0, 1, 0), true));

    clock.setInstant(kst(2037, 12, 7, 10));
    answerDeletes.delete(new DeleteQuestionAnswerCommand(b, petB, answer.answerId(), answer.version()));
    activation(admin, "2037-12-04", "2037-12-06")
        .andExpect(content().json(firstRecords("2037-12-04", 0, 0, 1), true));

    diaryDeletes.delete(new DeleteDiaryEntryCommand(b, petB, diary.diaryId(), diary.version()));
    activation(admin, "2037-12-04", "2037-12-06")
        .andExpect(content().json(firstRecords("2037-12-04", 0, 0, 0), true));
  }

  @Test
  @DisplayName("#751-S2 [동시성] 집계 도중 다른 트랜잭션이 기록을 하드 삭제하고 커밋해도 집계를 시작한 시점의 기록으로 센다")
  void firstRecordsFromOneSnapshot() throws Exception {
    clock.setInstant(kst(2040, 3, 1, 9));
    long admin = admin();
    long author = member("C");
    var diary = diaryAt(author, pet(author), kst(2040, 3, 3, 10));
    // 질문 답변 작성자를 모으는 사이 다른 트랜잭션이 일기를 지우고 커밋한다. 일기 쪽 조회가 이 앞이든 뒤든
    // READ COMMITTED라면 후보나 최초 시각 중 하나를 놓쳐 0명이 된다
    doAnswer(call -> {
      CompletableFuture.runAsync(() -> jdbc.update("delete from diary_entries where id=?", diary.diaryId())).join();
      return call.callRealMethod();
    }).when(questionAuthors).authorsAnsweredBetween(any(), any());

    activation(admin, "2040-03-03", "2040-03-03").andExpect(status().isOk())
        .andExpect(content().json(firstRecords("2040-03-03", 1), true));
    // 삭제는 커밋됐으므로 다음 집계부터 0명이다
    activation(admin, "2040-03-03", "2040-03-03")
        .andExpect(content().json(firstRecords("2040-03-03", 0), true));
  }

  @Test
  @DisplayName("#751-S3 시작일 자정은 포함하고 종료일 다음 날 자정은 빼며, 비로그인 401·일반 회원과 권한 회수 세션 403이다")
  void periodBoundaryAndAdminAccess() throws Exception {
    clock.setInstant(kst(2038, 2, 1, 9));
    long admin = admin();
    long user = member("일반");
    long atStart = member("시작"), atEnd = member("끝");
    diaryAt(atStart, pet(atStart), kst(2038, 2, 3, 0));
    answerAt(atEnd, pet(atEnd), kst(2038, 2, 6, 0));

    mvc.perform(get(URL).param("from", "2038-02-03").param("to", "2038-02-05")).andExpect(status().isUnauthorized());
    as(user, "USER", "2038-02-03", "2038-02-05").andExpect(status().isForbidden());
    activation(admin, "2038-02-03", "2038-02-05").andExpect(status().isOk())
        .andExpect(content().json(firstRecords("2038-02-03", 1, 0, 0), true));

    // 시작일이 종료일보다 늦거나 날짜 형식이 아니면 400이다
    activation(admin, "2038-02-05", "2038-02-03").andExpect(status().isBadRequest());
    activation(admin, "2038-2-3", "2038-02-05").andExpect(status().isBadRequest());
    // 네 자리 연도만 받는다. 확장 연도는 기간 계산에서 날짜 범위를 넘으므로 입력 단계에서 거절한다
    activation(admin, "+999999999-12-31", "+999999999-12-31").andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    jdbc.update("update member set role='USER' where id=?", admin);
    activation(admin, "2038-02-03", "2038-02-05").andExpect(status().isForbidden());
  }

  ResultActions activation(long member, String from, String to) throws Exception {
    return as(member, "ADMIN", from, to);
  }

  ResultActions as(long member, String role, String from, String to) throws Exception {
    return mvc.perform(get(URL).param("from", from).param("to", to)
        .with(jwt().jwt(j -> j.subject("" + member).claim("role", role))
            .authorities(new SimpleGrantedAuthority("ROLE_" + role))));
  }

  // 날짜와 건수만 담긴 응답. 첫 날짜부터 하루씩 늘린다. 가입 건수는 0이다
  static String firstRecords(String first, long... counts) {
    return days(first, new long[counts.length], counts);
  }

  // 첫 기록 건수는 0이다
  static String signups(String first, long... counts) {
    return days(first, counts, new long[counts.length]);
  }

  static String days(String first, long[] signupCounts, long[] firstRecordCounts) {
    var start = LocalDate.parse(first);
    var rows = new java.util.ArrayList<String>();
    for (int i = 0; i < firstRecordCounts.length; i++)
      rows.add("{\"date\":\"%s\",\"signupCount\":%d,\"firstRecordCount\":%d}"
          .formatted(start.plusDays(i), signupCounts[i], firstRecordCounts[i]));
    return "[" + String.join(",", rows) + "]";
  }

  static Instant kst(int year, int month, int day, int hour) {
    return kst(year, month, day, hour, 0);
  }

  static Instant kst(int year, int month, int day, int hour, int minute) {
    return LocalDate.of(year, month, day).atTime(hour, minute).atZone(SEOUL).toInstant();
  }

  long admin() {
    long id = member("운영 담당");
    jdbc.update("update member set role='ADMIN' where id=?", id);
    return id;
  }

  long member(String name) {
    return members.signUp(tokens.command(UUID.randomUUID() + "@admin-metrics.test", "Password123!", name)).id();
  }

  long memberAt(String name, Instant at) {
    clock.setInstant(at);
    return member(name);
  }

  long pet(long owner) {
    return pets.createReadyPet(owner, "보리", "DOG", null).petId();
  }

  GetDiaryEntryResult diaryAt(long author, long pet, Instant at) {
    clock.setInstant(at);
    return diaries.create(new CreateDiaryEntryCommand(author, pet, "오늘의 일기", at.atZone(SEOUL).toLocalDate(), "기록"));
  }

  QuestionAnswerResult answerAt(long author, long pet, Instant at) {
    clock.setInstant(at);
    modes.changeMode(new ChangePetModeCommand(author, pet, "ACTIVE"));
    long prompt = prompts.ensure(new EnsureCurrentQuestionPromptCommand(author, pet)).current().prompt().promptId();
    return answers.create(new CreateQuestionAnswerCommand(author, pet, prompt, "오늘의 답변", List.of())).answer();
  }
}
