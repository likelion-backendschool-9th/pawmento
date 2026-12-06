package com.pawmento.question;

import static org.assertj.core.api.Assertions.assertThat;

import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.pet.application.port.in.ChangePetModeCommand;
import com.pawmento.pet.application.port.in.ChangePetModeUseCase;
import com.pawmento.question.application.port.in.CreateQuestionAnswerCommand;
import com.pawmento.question.application.port.in.CreateQuestionAnswerUseCase;
import com.pawmento.question.application.port.in.DeleteQuestionAnswerCommand;
import com.pawmento.question.application.port.in.DeleteQuestionAnswerUseCase;
import com.pawmento.question.application.port.in.EditQuestionAnswerCommand;
import com.pawmento.question.application.port.in.EditQuestionAnswerUseCase;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptCommand;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptUseCase;
import com.pawmento.question.application.port.in.FindFirstQuestionAnswerTimesQuery;
import com.pawmento.question.application.port.in.FindFirstQuestionAnswerTimesResult.Author;
import com.pawmento.question.application.port.in.FindFirstQuestionAnswerTimesUseCase;
import com.pawmento.question.application.port.in.ListQuestionAnswerAuthorsQuery;
import com.pawmento.question.application.port.in.ListQuestionAnswerAuthorsUseCase;
import com.pawmento.question.application.port.in.QuestionAnswerResult;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import com.pawmento.support.TestClock;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 관리자 첫 기록 집계가 부르는 질문 답변 조회다(docs/admin/activation-metrics.md #751-R2, #802).
// 다른 테스트의 답변도 같은 테이블에 있어, 기간 조회는 이 테스트가 만든 작성자만 포함 여부로 확인한다
@PawmentoSpringTest
class QuestionAnswerFirstRecordScenarioTest {
  static final Instant FROM = Instant.parse("2025-02-04T15:00:00Z"); // 2025-02-05 00:00 KST
  static final Instant TO_EXCLUSIVE = Instant.parse("2025-02-06T15:00:00Z"); // 2025-02-07 00:00 KST

  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired PetRegistrationPhotos pets;
  @Autowired ChangePetModeUseCase modes;
  @Autowired EnsureCurrentQuestionPromptUseCase prompts;
  @Autowired CreateQuestionAnswerUseCase answers;
  @Autowired EditQuestionAnswerUseCase edits;
  @Autowired DeleteQuestionAnswerUseCase deletes;
  @Autowired ListQuestionAnswerAuthorsUseCase authors;
  @Autowired FindFirstQuestionAnswerTimesUseCase firstTimes;
  @Autowired TestClock clock;

  @AfterEach
  void resetClock() {
    clock.reset();
  }

  @Test
  @DisplayName("#802-S1 기간 안에 답변을 저장한 작성자를 모드와 상관없이 중복 없이 돌려준다. 시작 시각은 포함하고 끝 시각과 수정만 한 작성자는 뺀다")
  void authorsInPeriod() {
    clock.setInstant(FROM.minusSeconds(86_400));
    long inside = member("기간 안");
    long editedOnly = member("수정만");
    long atEnd = member("끝 시각");
    long dailyPet = pet(inside);
    long gardenPet = pet(inside);
    long editedPet = pet(editedOnly);
    long endPet = pet(atEnd);

    var old = answerAt(editedOnly, editedPet, "ACTIVE", FROM.minusSeconds(1));
    answerAt(inside, dailyPet, "ACTIVE", FROM);
    answerAt(inside, gardenPet, "GARDEN", FROM.plusSeconds(3_600));
    clock.setInstant(FROM.plusSeconds(7_200));
    edits.edit(new EditQuestionAnswerCommand(editedOnly, editedPet, old.answerId(), "고친 답변",
        old.version()));
    answerAt(atEnd, endPet, "ACTIVE", TO_EXCLUSIVE);

    var found = authors.list(new ListQuestionAnswerAuthorsQuery(FROM, TO_EXCLUSIVE)).memberIds();

    assertThat(found).contains(inside).doesNotContain(editedOnly, atEnd);
    assertThat(Collections.frequency(found, inside)).as("일상·정원 답변 2개").isEqualTo(1);
    assertThat(found).isSorted();
  }

  @Test
  @DisplayName("#802-S2 #802-S3 작성자별 최초 저장 시각은 모드와 기간 이전 답변까지 보고,"
      + " 답변을 지우면 남은 답변으로 다시 계산하며 남은 답변이 없으면 뺀다")
  void firstTimesFollowRemainingAnswers() {
    Instant earliest = FROM.minusSeconds(30L * 86_400);
    clock.setInstant(earliest.minusSeconds(86_400));
    long writer = member("답변 작성자");
    long diaryOnly = member("일기만 쓴 회원");
    long gardenPet = pet(writer);
    long dailyPet = pet(writer);
    var first = answerAt(writer, gardenPet, "GARDEN", earliest);
    var second = answerAt(writer, dailyPet, "ACTIVE", FROM.plusSeconds(60));

    assertThat(find(writer, diaryOnly)).as("기간 이전 정원 답변 포함, 답변 없는 회원은 빠짐")
        .containsExactly(new Author(writer, earliest));

    clock.setInstant(FROM.plusSeconds(120));
    deletes.delete(
        new DeleteQuestionAnswerCommand(writer, gardenPet, first.answerId(), first.version()));
    assertThat(find(writer, diaryOnly)).as("가장 이른 답변을 지운 뒤")
        .containsExactly(new Author(writer, FROM.plusSeconds(60)));

    deletes.delete(
        new DeleteQuestionAnswerCommand(writer, dailyPet, second.answerId(), second.version()));
    assertThat(find(writer, diaryOnly)).as("남은 답변이 없을 때").isEmpty();
  }

  List<Author> find(Long... memberIds) {
    return firstTimes.find(new FindFirstQuestionAnswerTimesQuery(List.of(memberIds))).authors();
  }

  long member(String name) {
    return members
        .signUp(tokens.command(UUID.randomUUID() + "@first-answer.test", "Password123!", name))
        .id();
  }

  long pet(long owner) {
    return pets.createReadyPet(owner, "보리", "DOG", null).petId();
  }

  // 그 시각에 아이의 모드를 바꾸고 현재 질문에 답한다
  QuestionAnswerResult answerAt(long author, long pet, String mode, Instant at) {
    clock.setInstant(at);
    modes.changeMode(new ChangePetModeCommand(author, pet, mode));
    long prompt =
        prompts
            .ensure(new EnsureCurrentQuestionPromptCommand(author, pet))
            .current()
            .prompt()
            .promptId();
    return answers
        .create(new CreateQuestionAnswerCommand(author, pet, prompt, "오늘의 답변", List.of()))
        .answer();
  }
}
