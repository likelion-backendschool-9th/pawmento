package com.pawmento.question;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import com.pawmento.member.application.port.in.*;
import com.pawmento.pet.application.port.in.*;
import com.pawmento.question.application.port.in.*;
import com.pawmento.support.SignUpTokens;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6) 2·3번(#511)에 있다.
// 이 테스트는 question이 맡는 부분(답변, 첨부 참조, 반려동물 기준일 때 배정·진행)만 확인한다.
// 회원 삭제와 묶는 것은 member의 마지막 PR이 한다. 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다
@SpringBootTest(
    properties = {
      "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
      "pawmento.media.worker.enabled=false"
    })
@Import(TestcontainersConfiguration.class)
class QuestionPurgeScenarioTest {
  @Autowired SignUpTokens signUpTokens;
  @Autowired SignUpMemberUseCase members;
  @Autowired CreatePetUseCase pets;
  @Autowired EnsureCurrentQuestionPromptUseCase prompts;
  @Autowired CreateQuestionAnswerUseCase answers;
  @Autowired PurgeQuestionRecordsUseCase purge;
  @Autowired SaveMediaAssetPort saveMedia;
  @Autowired TransactionTemplate tx;
  @Autowired JdbcTemplate jdbc;
  @Autowired Clock clock;

  @Test
  @DisplayName(
      "#155-S14 (질문 답변 부분) 작성자 기준으로 지우면 그 회원의 답변·첨부 참조가 반려동물과 상관없이 모두 없어지고 사진은 DELETING이다. 질문 배정·진행과 다른 회원의 답변은 그대로다(Q8)")
  void deleteWrittenBy() {
    long writer = member();
    long other = member();
    long first = pet(writer, "보리");
    long second = pet(writer, "구름");
    long otherPet = pet(other, "하루");
    long photo = asset(first, writer);
    long withPhoto = answer(writer, first, photo);
    long withoutPhoto = answer(writer, second);
    long kept = answer(other, otherPet);
    long promptsBefore = count("question_prompt", first);
    long progressBefore = count("question_progress", first);

    tx.executeWithoutResult(status -> purge.deleteWrittenBy(writer));

    assertThat(exists(withPhoto)).as("사진이 있던 답변").isFalse();
    assertThat(exists(withoutPhoto)).as("다른 반려동물의 답변").isFalse();
    assertThat(attachments(withPhoto)).as("첨부 연결").isZero();
    assertThat(state(photo)).as("첨부 사진").isEqualTo("DELETING");
    assertThat(count("question_prompt", first)).as("질문 배정").isEqualTo(promptsBefore).isPositive();
    assertThat(count("question_progress", first)).as("진행 위치").isEqualTo(progressBefore).isPositive();
    assertThat(exists(kept)).as("다른 회원의 답변").isTrue();
  }

  @Test
  @DisplayName(
      "#155-S20 (질문 부분) 반려동물 기준으로 지우면 그 반려동물의 답변·질문 배정·진행 위치가 모두 없어지고, 다른 반려동물은 그대로다. 하드 삭제 트랜잭션 밖에서는 부를 수 없다")
  void deleteOfPet() {
    long owner = member();
    long target = pet(owner, "콩이");
    long other = pet(owner, "보리");
    long photo = asset(target, owner);
    long removed = answer(owner, target, photo);
    long kept = answer(owner, other);

    assertThatThrownBy(() -> purge.deleteOfPet(target))
        .as("트랜잭션 밖")
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThat(exists(removed)).isTrue();

    tx.executeWithoutResult(status -> purge.deleteOfPet(target));

    assertThat(exists(removed)).as("답변").isFalse();
    assertThat(state(photo)).as("첨부 사진").isEqualTo("DELETING");
    assertThat(count("question_prompt", target)).as("질문 배정").isZero();
    assertThat(count("question_progress", target)).as("진행 위치").isZero();
    assertThat(exists(kept)).as("다른 반려동물의 답변").isTrue();
    assertThat(count("question_prompt", other)).as("다른 반려동물의 질문 배정").isPositive();
  }

  long member() {
    return members
        .signUp(signUpTokens.command(UUID.randomUUID() + "@test.example", "Password123!", "보리 가족"))
        .id();
  }

  long pet(long owner, String name) {
    return pets.create(new CreatePetCommand(owner, name, "DOG", null, null)).petId();
  }

  // 지금 배정된 질문에 답한다. 사진을 주면 첨부한다
  long answer(long member, long pet, Long... photos) {
    long prompt =
        prompts
            .ensure(new EnsureCurrentQuestionPromptCommand(member, pet))
            .current()
            .prompt()
            .promptId();
    return answers
        .create(new CreateQuestionAnswerCommand(member, pet, prompt, "공을 쫓은 날", List.of(photos)))
        .answer()
        .answerId();
  }

  long asset(long pet, long owner) {
    var now = clock.instant().minusSeconds(60);
    var a =
        MediaAsset.create(
            owner,
            pet,
            "QUESTION_ANSWER_ATTACHMENT",
            "photo-source.png",
            "image/png",
            10,
            UUID.randomUUID().toString(),
            now);
    a.begin(now);
    a.received(new StoredUpload(10, "a".repeat(64)), now);
    a.validated(
        new VerifiedMedia(
            UUID.randomUUID().toString(), "image/png", 10, "a".repeat(64), null, 1, 1, 5L),
        now);
    return saveMedia.save(a).getId();
  }

  boolean exists(long answer) {
    return jdbc.queryForObject("select count(*) from question_answer where id=?", Long.class, answer)
        > 0;
  }

  long attachments(long answer) {
    return jdbc.queryForObject(
        "select count(*) from question_answer_attachment where answer_id=?", Long.class, answer);
  }

  long count(String table, long pet) {
    return jdbc.queryForObject("select count(*) from " + table + " where pet_id=?", Long.class, pet);
  }

  String state(long asset) {
    return jdbc.queryForObject("select status from media_assets where id=?", String.class, asset);
  }
}
