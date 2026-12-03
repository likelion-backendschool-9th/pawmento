package com.pawmento.postcard;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.CreatePetUseCase;
import com.pawmento.postcard.application.port.in.PurgePostcardsUseCase;
import com.pawmento.support.SignUpTokens;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)의 도메인별 정리 포트(#155-S36, #511)에 있다.
// 회원 삭제와 묶는 것은 member의 마지막 PR이 한다. 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다.
// 엽서는 생성 흐름(외부 그림 생성)을 거치지 않으려고 완성된 행을 DB에 직접 넣는다. 파일은 기존 정리 작업이 지우므로 여기서 보지 않는다
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
@Import(TestcontainersConfiguration.class)
class PostcardPurgeScenarioTest {
  @Autowired SignUpTokens signUpTokens;
  @Autowired SignUpMemberUseCase members;
  @Autowired CreatePetUseCase pets;
  @Autowired PurgePostcardsUseCase purge;
  @Autowired TransactionTemplate tx;
  @Autowired JdbcTemplate jdbc;

  @Test
  @DisplayName(
      "#155-S36 작성자 기준으로 지우면 그 회원이 만든 엽서가 반려동물과 상관없이 모두 없어지고 그 회원의 하루 사용량도 없어진다. 다른 회원의 엽서·사용량과 전체 하루 횟수는 그대로다(Q10)")
  void deleteWrittenBy() {
    long writer = member();
    long other = member();
    long own = pet(writer, "보리");
    long haru = pet(other, "하루");
    long onOwnPet = postcard(own, writer);
    // #526 전에 가족 반려동물의 기록으로 만든 엽서도 만든 사람 기준으로 지운다
    long onFamilyPet = postcard(haru, writer);
    long kept = postcard(haru, other);
    LocalDate day = newDay();
    usage(day, writer, 2);
    usage(day, other, 1);
    jdbc.update("insert into postcard_daily_total(usage_date, count) values (?, 3)", day);

    tx.executeWithoutResult(status -> purge.deleteWrittenBy(writer));

    assertThat(exists(onOwnPet)).as("자기 반려동물의 엽서").isFalse();
    assertThat(exists(onFamilyPet)).as("가족 반려동물에서 만든 엽서").isFalse();
    assertThat(exists(kept)).as("다른 회원의 엽서").isTrue();
    assertThat(usageCount(day, writer)).as("그 회원의 하루 사용량").isZero();
    assertThat(usageCount(day, other)).as("다른 회원의 하루 사용량").isEqualTo(1);
    assertThat(jdbc.queryForObject(
            "select count from postcard_daily_total where usage_date = ?", Integer.class, day))
        .as("전체 하루 횟수")
        .isEqualTo(3);
  }

  @Test
  @DisplayName(
      "#155-S36 반려동물 기준으로 지우면 그 반려동물의 엽서가 만든 사람과 상관없이 모두 없어지고, 다른 반려동물의 엽서는 그대로다. 하드 삭제 트랜잭션 밖에서는 부를 수 없다")
  void deleteOfPet() {
    long owner = member();
    long formerFamily = member();
    long target = pet(owner, "콩이");
    long byOwner = postcard(target, owner);
    long byFormerFamily = postcard(target, formerFamily);
    long kept = postcard(pet(owner, "구름"), owner);

    assertThatThrownBy(() -> purge.deleteOfPet(target))
        .as("트랜잭션 밖")
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThat(exists(byOwner)).isTrue();

    tx.executeWithoutResult(status -> purge.deleteOfPet(target));

    assertThat(exists(byOwner)).as("소유자의 엽서").isFalse();
    assertThat(exists(byFormerFamily)).as("예전 가족의 엽서").isFalse();
    assertThat(exists(kept)).as("다른 반려동물의 엽서").isTrue();
  }

  long member() {
    return members
        .signUp(signUpTokens.command(UUID.randomUUID() + "@test.example", "Password123!", "엽서 보호자"))
        .id();
  }

  long pet(long owner, String name) {
    return pets.create(new CreatePetCommand(owner, name, "DOG", null, null)).petId();
  }

  // 완성된 엽서 행을 넣는다
  long postcard(long pet, long owner) {
    return jdbc.queryForObject(
        """
        insert into postcards (pet_id, owner_member_id, source_kind, source_id, source_content,
          source_pet_species, generator, title, text, status, requested_on, created_at, completed_at)
        values (?, ?, 'DIARY', 1, '산책한 날', 'DOG', 'fake', '엽서', '오늘도 신났어', 'COMPLETED',
          current_date, now(), now())
        returning id
        """,
        Long.class,
        pet,
        owner);
  }

  void usage(LocalDate day, long member, int count) {
    jdbc.update(
        "insert into postcard_daily_usage(usage_date, member_id, count) values (?, ?, ?)",
        day,
        member,
        count);
  }

  long usageCount(LocalDate day, long member) {
    return jdbc.queryForObject(
        "select count(*) from postcard_daily_usage where usage_date = ? and member_id = ?",
        Long.class,
        day,
        member);
  }

  boolean exists(long postcard) {
    return jdbc.queryForObject("select count(*) from postcards where id = ?", Long.class, postcard)
        > 0;
  }

  // 전체 하루 횟수 행은 날짜가 기본 키라, 다른 테스트와 겹치지 않는 먼 날짜를 쓴다
  static LocalDate newDay() {
    return LocalDate.of(2090, 1, 1).plusDays(ThreadLocalRandom.current().nextInt(0, 3000));
  }
}
