package com.pawmento.diary;

import static org.assertj.core.api.Assertions.assertThat;

import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.DeleteDiaryEntryCommand;
import com.pawmento.diary.application.port.in.DeleteDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.EditDiaryEntryCommand;
import com.pawmento.diary.application.port.in.EditDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.FindFirstDiaryTimesQuery;
import com.pawmento.diary.application.port.in.FindFirstDiaryTimesResult.Author;
import com.pawmento.diary.application.port.in.FindFirstDiaryTimesUseCase;
import com.pawmento.diary.application.port.in.GetDiaryEntryResult;
import com.pawmento.diary.application.port.in.ListDiaryAuthorsQuery;
import com.pawmento.diary.application.port.in.ListDiaryAuthorsUseCase;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import com.pawmento.support.TestClock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 관리자 첫 기록 집계가 부르는 일기 조회다(docs/admin/activation-metrics.md #751-R2, #802).
// 다른 테스트의 일기도 같은 테이블에 있어, 기간 조회는 이 테스트가 만든 작성자만 포함 여부로 확인한다
@PawmentoSpringTest
class DiaryFirstRecordScenarioTest {
  static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
  static final Instant FROM = Instant.parse("2025-01-04T15:00:00Z"); // 2025-01-05 00:00 KST
  static final Instant TO_EXCLUSIVE = Instant.parse("2025-01-06T15:00:00Z"); // 2025-01-07 00:00 KST

  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired PetRegistrationPhotos pets;
  @Autowired CreateDiaryEntryUseCase diaries;
  @Autowired EditDiaryEntryUseCase edits;
  @Autowired DeleteDiaryEntryUseCase deletes;
  @Autowired ListDiaryAuthorsUseCase authors;
  @Autowired FindFirstDiaryTimesUseCase firstTimes;
  @Autowired TestClock clock;

  @AfterEach
  void resetClock() {
    clock.reset();
  }

  @Test
  @DisplayName("#802-S1 기간 안에 일기를 저장한 작성자를 중복 없이 돌려준다. 시작 시각은 포함하고 끝 시각과 수정만 한 작성자는 뺀다")
  void authorsInPeriod() {
    clock.setInstant(FROM.minusSeconds(86_400));
    long inside = member("기간 안");
    long editedOnly = member("수정만");
    long atEnd = member("끝 시각");
    long insidePet = pet(inside);
    long editedPet = pet(editedOnly);
    long endPet = pet(atEnd);

    var old = diaryAt(editedOnly, editedPet, FROM.minusSeconds(1));
    diaryAt(inside, insidePet, FROM);
    diaryAt(inside, insidePet, FROM.plusSeconds(3_600));
    clock.setInstant(FROM.plusSeconds(7_200));
    edits.edit(new EditDiaryEntryCommand(editedOnly, editedPet, old.diaryId(), "고친 일기",
        old.recordedDate(), old.version()));
    diaryAt(atEnd, endPet, TO_EXCLUSIVE);

    var found = authors.list(new ListDiaryAuthorsQuery(FROM, TO_EXCLUSIVE)).memberIds();

    assertThat(found).contains(inside).doesNotContain(editedOnly, atEnd);
    assertThat(Collections.frequency(found, inside)).as("같은 작성자의 일기 2개").isEqualTo(1);
    assertThat(found).isSorted();
  }

  @Test
  @DisplayName("#802-S2 #802-S3 작성자별 최초 저장 시각은 기간 이전 일기까지 보고, 일기를 지우면 남은 일기로 다시 계산하며 남은 일기가 없으면 뺀다")
  void firstTimesFollowRemainingDiaries() {
    Instant earliest = FROM.minusSeconds(30L * 86_400);
    clock.setInstant(earliest.minusSeconds(86_400));
    long writer = member("일기 작성자");
    long answerOnly = member("답변만 한 회원");
    long pet = pet(writer);
    var first = diaryAt(writer, pet, earliest);
    var second = diaryAt(writer, pet, FROM.plusSeconds(60));

    assertThat(find(writer, answerOnly)).as("기간 이전 일기 포함, 일기 없는 회원은 빠짐")
        .containsExactly(new Author(writer, earliest));

    clock.setInstant(FROM.plusSeconds(120));
    deletes.delete(new DeleteDiaryEntryCommand(writer, pet, first.diaryId(), first.version()));
    assertThat(find(writer, answerOnly)).as("가장 이른 일기를 지운 뒤")
        .containsExactly(new Author(writer, FROM.plusSeconds(60)));

    deletes.delete(new DeleteDiaryEntryCommand(writer, pet, second.diaryId(), second.version()));
    assertThat(find(writer, answerOnly)).as("남은 일기가 없을 때").isEmpty();
  }

  List<Author> find(Long... memberIds) {
    return firstTimes.find(new FindFirstDiaryTimesQuery(List.of(memberIds))).authors();
  }

  long member(String name) {
    return members
        .signUp(tokens.command(UUID.randomUUID() + "@first-diary.test", "Password123!", name))
        .id();
  }

  long pet(long owner) {
    return pets.createReadyPet(owner, "보리", "DOG", null).petId();
  }

  // 그 시각에 저장한 일기. 기록 날짜는 저장 시각의 한국 날짜다
  GetDiaryEntryResult diaryAt(long author, long pet, Instant at) {
    clock.setInstant(at);
    return diaries.create(new CreateDiaryEntryCommand(author, pet, "오늘의 일기",
        at.atZone(SEOUL).toLocalDate(), "첫 기록"));
  }
}
