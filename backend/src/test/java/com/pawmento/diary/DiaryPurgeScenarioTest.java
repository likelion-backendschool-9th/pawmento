package com.pawmento.diary;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.diary.application.port.in.*;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import com.pawmento.pet.application.port.in.*;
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
// 이 테스트는 diary가 맡는 부분(다이어리, 첨부 참조, 지도 핀)만 확인한다. 회원 삭제와 묶는 것은 member의 마지막 PR이 한다.
// 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다
@SpringBootTest(
    properties = {
      "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
      "pawmento.media.worker.enabled=false"
    })
@Import({TestcontainersConfiguration.class, DiaryScenarioTest.Time.class})
class DiaryPurgeScenarioTest {
  static final long WRITER = 9001L;
  static final long OTHER = 9002L;

  @Autowired JdbcTemplate jdbc;
  @Autowired CreatePetUseCase pets;
  @Autowired CreateDiaryEntryUseCase create;
  @Autowired PurgeDiariesUseCase purge;
  @Autowired SaveMediaAssetPort save;
  @Autowired TransactionTemplate tx;
  @Autowired Clock clock;

  @Test
  @DisplayName(
      "#155-S14 (다이어리 부분) 작성자 기준으로 지우면 그 회원의 다이어리·지도 핀·첨부 참조가 반려동물과 상관없이 모두 없어지고, 마지막 참조가 풀린 사진은 DELETING이다. 다른 회원의 다이어리는 그대로다")
  void deleteWrittenBy() {
    long first = pet(WRITER, "보리");
    long second = pet(WRITER, "구름");
    long other = pet(OTHER, "하루");
    long photo = asset(first, WRITER);
    long withPhoto = diary(WRITER, first, photo);
    long withoutPhoto = diary(WRITER, second);
    long kept = diary(OTHER, other);
    assertThat(pins(withPhoto)).as("지우기 전 지도 핀").isEqualTo(1);

    tx.executeWithoutResult(status -> purge.deleteWrittenBy(WRITER));

    assertThat(exists(withPhoto)).as("사진이 있던 다이어리").isFalse();
    assertThat(exists(withoutPhoto)).as("다른 반려동물의 다이어리").isFalse();
    assertThat(pins(withPhoto)).as("지도 핀").isZero();
    assertThat(attachments(withPhoto)).as("첨부 연결").isZero();
    assertThat(state(photo)).as("첨부 사진").isEqualTo("DELETING");
    assertThat(exists(kept)).as("다른 회원의 다이어리").isTrue();
    assertThat(pins(kept)).as("다른 회원의 지도 핀").isEqualTo(1);
  }

  @Test
  @DisplayName(
      "#155-S20 (다이어리 부분) 반려동물 기준으로 지우면 그 반려동물의 다이어리가 작성자와 상관없이 모두 없어지고, 다른 반려동물의 다이어리는 그대로다. 하드 삭제 트랜잭션 밖에서는 부를 수 없다")
  void deleteOfPet() {
    long target = pet(WRITER, "콩이");
    long other = pet(WRITER, "보리");
    long photo = asset(target, WRITER);
    long first = diary(WRITER, target, photo);
    long second = diary(WRITER, target);
    long kept = diary(WRITER, other);

    assertThatThrownBy(() -> purge.deleteOfPet(target))
        .as("트랜잭션 밖")
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThat(exists(first)).isTrue();

    tx.executeWithoutResult(status -> purge.deleteOfPet(target));

    assertThat(exists(first)).isFalse();
    assertThat(exists(second)).isFalse();
    assertThat(pins(first)).as("지도 핀").isZero();
    assertThat(state(photo)).as("첨부 사진").isEqualTo("DELETING");
    assertThat(exists(kept)).as("다른 반려동물의 다이어리").isTrue();
  }

  long pet(long owner, String name) {
    return pets.create(new CreatePetCommand(owner, name, "DOG", null, null)).petId();
  }

  // 위치(지도 핀)가 있는 다이어리를 만든다. 사진을 주면 첨부한다
  long diary(long writer, long pet, Long... photos) {
    return create
        .create(
            new CreateDiaryEntryCommand(
                writer,
                pet,
                "산책했다",
                LocalDate.of(2026, 11, 17),
                new DiaryWriteFeatures(
                    List.of(photos), DiaryLocationChange.manual(37.5, 127.0, "공원")),
                "산책"))
        .diaryId();
  }

  long asset(long pet, long owner) {
    var now = clock.instant().minusSeconds(60);
    var a =
        MediaAsset.create(
            owner,
            pet,
            "DIARY_ATTACHMENT",
            "file",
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
    return save.save(a).getId();
  }

  boolean exists(long diary) {
    return jdbc.queryForObject("select count(*) from diary_entries where id=?", Long.class, diary)
        > 0;
  }

  long pins(long diary) {
    return jdbc.queryForObject(
        "select count(*) from diary_location where diary_id=?", Long.class, diary);
  }

  long attachments(long diary) {
    return jdbc.queryForObject(
        "select count(*) from diary_attachments where diary_id=?", Long.class, diary);
  }

  String state(long asset) {
    return jdbc.queryForObject("select status from media_assets where id=?", String.class, asset);
  }
}
