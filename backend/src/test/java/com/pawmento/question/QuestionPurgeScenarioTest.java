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

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)의 도메인별 정리 포트(#155-S32, #511)에 있다.
// question이 맡는 부분(답변, 첨부 참조, 반려동물 기준일 때 배정·진행)만 확인한다.
// 회원 삭제와 묶는 것은 member의 마지막 PR이 한다. 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다.
// 가족이 남긴 답변은 가족 가입 없이 만들려고, 다른 회원으로 쓴 뒤 작성자를 DB에서 바꾼다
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
      "#155-S32 작성자 기준으로 지우면 그 회원이 가족 반려동물과 자기 반려동물에 쓴 답변·첨부 참조가 저장 값이 어긋난 답변까지 모두 없어지고 사진은 DELETING이다. 같은 질문에 다른 가족이 쓴 답변과 질문 배정의 완료 시각·진행 값은 그대로다(Q8)")
  void deleteWrittenBy() {
    long writer = member();
    long other = member();
    long haru = pet(other, "하루");
    long own = pet(writer, "보리");
    long prompt = prompt(other, haru);
    long photo = asset(haru, other);
    long onFamilyPet = answer(other, haru, prompt, photo);
    writtenBy(onFamilyPet, writer);
    long kept = answer(other, haru, prompt);
    long onOwnPet = answer(writer, own, prompt(writer, own));
    // 공백뿐인 내용은 저장은 되지만 도메인 복원에서 거절된다. 하드 삭제는 복원하지 않으므로 멈추지 않아야 한다
    jdbc.update("update question_answer set content='   ' where id=?", onOwnPet);
    var promptsBefore = rows("select id, completed_at from question_prompt where pet_id=? order by id", haru);
    var progressBefore = rows("select * from question_progress where pet_id=? order by mode", haru);

    tx.executeWithoutResult(status -> purge.deleteWrittenBy(writer));

    assertThat(exists(onFamilyPet)).as("가족 반려동물에 쓴 답변").isFalse();
    assertThat(exists(onOwnPet)).as("자기 반려동물에 쓴 어긋난 답변").isFalse();
    assertThat(attachments(onFamilyPet)).as("첨부 연결").isZero();
    assertThat(state(photo)).as("첨부 사진").isEqualTo("DELETING");
    assertThat(exists(kept)).as("같은 질문에 다른 가족이 쓴 답변").isTrue();
    assertThat(rows("select id, completed_at from question_prompt where pet_id=? order by id", haru))
        .as("질문 배정과 완료 시각")
        .isEqualTo(promptsBefore)
        .isNotEmpty();
    assertThat(rows("select * from question_progress where pet_id=? order by mode", haru))
        .as("진행 값")
        .isEqualTo(progressBefore)
        .isNotEmpty();
  }

  @Test
  @DisplayName(
      "#155-S32 반려동물 기준으로 지우면 그 반려동물의 답변이 예전 가족이 쓴 것까지 모두 없어지고, 아직 답하지 않은 배정이 있어도 질문 배정·진행 위치가 모두 없어진다. 다른 반려동물은 그대로이고, 하드 삭제 트랜잭션 밖에서는 부를 수 없다")
  void deleteOfPet() {
    long owner = member();
    long formerFamily = member();
    long target = pet(owner, "콩이");
    long other = pet(owner, "보리");
    long prompt = prompt(owner, target);
    long photo = asset(target, owner);
    long byFormerFamily = answer(owner, target, prompt);
    writtenBy(byFormerFamily, formerFamily);
    long byOwner = answer(owner, target, prompt, photo);
    long kept = answer(owner, other, prompt(owner, other));
    // 회차가 끝난 뒤 다음 질문을 받아, 진행이 아직 답하지 않은 배정을 가리키게 한다(fk_question_progress_current)
    long unanswered = prompt(owner, target);
    assertThat(unanswered).as("답하지 않은 새 배정").isNotEqualTo(prompt);

    assertThatThrownBy(() -> purge.deleteOfPet(target))
        .as("트랜잭션 밖")
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThat(exists(byOwner)).isTrue();

    tx.executeWithoutResult(status -> purge.deleteOfPet(target));

    assertThat(exists(byOwner)).as("소유자의 답변").isFalse();
    assertThat(exists(byFormerFamily)).as("예전 가족의 답변").isFalse();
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

  // 지금 배정된 질문을 받는다
  long prompt(long member, long pet) {
    return prompts
        .ensure(new EnsureCurrentQuestionPromptCommand(member, pet))
        .current()
        .prompt()
        .promptId();
  }

  // 그 질문에 답한다. 사진을 주면 첨부한다. 이미 완료된 질문에도 회원마다 한 번 답할 수 있다
  long answer(long member, long pet, long prompt, Long... photos) {
    return answers
        .create(new CreateQuestionAnswerCommand(member, pet, prompt, "공을 쫓은 날", List.of(photos)))
        .answer()
        .answerId();
  }

  // 가족이 쓴 것처럼 답변의 작성자를 바꾼다. 가족 가입 없이 같은 반려동물에 여러 회원의 답변을 만든다
  void writtenBy(long answer, long member) {
    jdbc.update("update question_answer set author_member_id=? where id=?", member, answer);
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

  List<Map<String, Object>> rows(String sql, long pet) {
    return jdbc.queryForList(sql, pet);
  }

  long count(String table, long pet) {
    return jdbc.queryForObject("select count(*) from " + table + " where pet_id=?", Long.class, pet);
  }

  String state(long asset) {
    return jdbc.queryForObject("select status from media_assets where id=?", String.class, asset);
  }
}
