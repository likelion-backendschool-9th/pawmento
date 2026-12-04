package com.pawmento.diary;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.diary.application.port.in.*;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import com.pawmento.pet.application.port.in.*;
import com.pawmento.support.PetRegistrationPhotos;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)의 도메인별 정리 포트(#155-S31, #511)에 있다.
// 회원 삭제와 묶는 것은 member의 마지막 PR이 한다. 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다.
// 가족이 남긴 다이어리는 가족 가입 없이 만들려고, 다른 회원으로 쓴 뒤 작성자(다이어리와 지도 핀)를 DB에서 바꾼다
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
  @Autowired PetRegistrationPhotos pets;
  @Autowired CreateDiaryEntryUseCase create;
  @Autowired PurgeDiariesUseCase purge;
  @Autowired SaveMediaAssetPort save;
  @Autowired TransactionTemplate tx;
  @Autowired Clock clock;

  @Test
  @DisplayName(
      "#155-S31 작성자 기준으로 지우면 그 회원이 가족 반려동물과 자기 반려동물에 쓴 다이어리·지도 핀·첨부 참조가 모두 없어지고 사진은 DELETING이다. 위치·제목이 어긋난 옛 다이어리도 지우고, 같은 반려동물에 다른 가족이 쓴 다이어리는 그대로다")
  void deleteWrittenBy() {
    long haru = pet(OTHER, "하루");
    long own = pet(WRITER, "보리");
    long photo = asset(haru, OTHER);
    long onFamilyPet = diary(OTHER, haru, photo);
    writtenBy(onFamilyPet, WRITER);
    long kept = diary(OTHER, haru);
    long onOwnPet = diary(WRITER, own);
    long legacy = diary(WRITER, own);
    breakLegacy(legacy);

    tx.executeWithoutResult(status -> purge.deleteWrittenBy(WRITER));

    assertThat(exists(onFamilyPet)).as("가족 반려동물에 쓴 다이어리").isFalse();
    assertThat(exists(onOwnPet)).as("자기 반려동물에 쓴 다이어리").isFalse();
    assertThat(exists(legacy)).as("위치·제목이 어긋난 옛 다이어리").isFalse();
    assertThat(pins(onFamilyPet) + pins(onOwnPet) + pins(legacy)).as("지도 핀").isZero();
    assertThat(attachments(onFamilyPet)).as("첨부 연결").isZero();
    assertThat(state(photo)).as("첨부 사진").isEqualTo("DELETING");
    assertThat(exists(kept)).as("같은 반려동물에 다른 가족이 쓴 다이어리").isTrue();
    assertThat(pins(kept)).as("다른 가족의 지도 핀").isEqualTo(1);
  }

  @Test
  @DisplayName(
      "#155-S31 반려동물 기준으로 지우면 그 반려동물의 다이어리가 예전 가족이 쓴 것까지 모두 없어지고, 다른 반려동물의 다이어리는 그대로다. 하드 삭제 트랜잭션 밖에서는 부를 수 없다")
  void deleteOfPet() {
    long target = pet(WRITER, "콩이");
    long other = pet(WRITER, "구름");
    long photo = asset(target, WRITER);
    long byOwner = diary(WRITER, target, photo);
    long byFormerFamily = diary(WRITER, target);
    writtenBy(byFormerFamily, OTHER);
    long kept = diary(WRITER, other);

    assertThatThrownBy(() -> purge.deleteOfPet(target))
        .as("트랜잭션 밖")
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThat(exists(byOwner)).isTrue();

    tx.executeWithoutResult(status -> purge.deleteOfPet(target));

    assertThat(exists(byOwner)).as("소유자의 다이어리").isFalse();
    assertThat(exists(byFormerFamily)).as("예전 가족의 다이어리").isFalse();
    assertThat(pins(byOwner) + pins(byFormerFamily)).as("지도 핀").isZero();
    assertThat(state(photo)).as("첨부 사진").isEqualTo("DELETING");
    assertThat(exists(kept)).as("다른 반려동물의 다이어리").isTrue();
  }

  long pet(long owner, String name) {
    return pets.createReadyPet(owner, name, "DOG", null).petId();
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

  // 가족이 쓴 것처럼 다이어리와 지도 핀의 작성자를 함께 바꾼다
  void writtenBy(long diary, long member) {
    jdbc.update("update diary_entries set created_by=? where id=?", member, diary);
    jdbc.update("update diary_location set created_by=? where diary_id=?", member, diary);
  }

  // 위치 원본이 없는 옛 다이어리로 만들고, 핀 작성자를 다르게 하고, 제목에 앞뒤 공백을 넣는다.
  // 앞뒤 공백 제목은 저장은 되지만 도메인 복원에서 거절된다(열이 100자라 긴 제목은 저장부터 안 된다).
  // 일반 삭제라면 위치 확인(DiaryLocationDataInvalidException)이나 복원(StoredDiaryTitleInvalidException)에서 멈춘다
  void breakLegacy(long diary) {
    jdbc.update(
        "update diary_entries set location_mode=null, location_latitude=null, location_longitude=null,"
            + " location_place_name=null, title=' x ' where id=?",
        diary);
    jdbc.update("update diary_location set created_by=? where diary_id=?", OTHER, diary);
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
