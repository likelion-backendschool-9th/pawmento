package com.pawmento.diary;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.diary.application.port.in.*;
import com.pawmento.map.application.exception.DiaryLocationPersistenceUnavailableException;
import com.pawmento.map.application.port.out.DiaryLocationStorePort;
import com.pawmento.map.application.port.out.LoadAddressPort;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.*;
import com.pawmento.pet.application.port.in.*;
import com.pawmento.support.PetRegistrationPhotos;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.*;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {
    "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
    "pawmento.media.worker.enabled=false", "pawmento.postcard.worker.enabled=false"
})
@Import({TestcontainersConfiguration.class, DiaryScenarioTest.Time.class})
class DiaryLocationErasureScenarioTest {
  @Autowired JdbcTemplate jdbc;
  @Autowired PetRegistrationPhotos pets;
  @Autowired CreateDiaryEntryUseCase create;
  @Autowired ListDiaryLocationErasureTargetsUseCase targets;
  @Autowired EraseDiaryLocationUseCase erase;
  @Autowired com.pawmento.map.application.port.in.GetDiaryLocationUseCase readPin;
  @Autowired com.pawmento.map.application.port.in.ReconcileDiaryLocationUseCase correctPin;
  @Autowired SaveMediaAssetPort assets;
  @Autowired TransactionTemplate tx;
  @Autowired Clock clock;
  @MockitoSpyBean DiaryLocationStorePort mapStore;
  @MockitoBean LoadAddressPort address;

  @Test
  @DisplayName("#597-S1 작성자·사진 기준 커서 파기로 가족 이탈/레거시/고아 핀까지 제거하고 사진·본문과 다른 가족 위치는 보존한다")
  void eraseTargetsAndPreserveStories() {
    long own = pet(9001), familyPet = pet(9002);
    long photo = photo(own, 9001), otherPhoto = photo(familyPet, 9002);
    long written = diary(9001, own, photo);
    long formerFamily = diary(9002, familyPet);
    jdbc.update("update diary_entries set created_by=9001 where id=?", formerFamily);
    jdbc.update("update diary_location set created_by=9001 where diary_id=?", formerFamily);
    long sharedPhoto = diary(9002, familyPet);
    automatic(written, photo);
    automatic(sharedPhoto, photo); // 과거 다른 작성자가 철회 사진을 사용한 상태도 가정한다.
    long keptManual = diary(9002, familyPet), keptAuto = diary(9002, familyPet);
    automatic(keptAuto, otherPhoto);
    long legacy = diary(9001, own);
    jdbc.update("update diary_entries set location_mode=null, title=' x ', location_latitude=null, location_longitude=null, location_place_name=null where id=?", legacy);
    jdbc.update("update diary_location set created_by=9002 where diary_id=?", legacy);
    long orphan = orphanPin(own, 9001);
    var story = jdbc.queryForMap("select title,content,created_by,author_name_snapshot,recorded_date,created_at from diary_entries where id=?", written);
    var attachment = jdbc.queryForList("select * from diary_attachments where diary_id=?", written);
    var keptManualRow = row(keptManual);
    var keptAutoRow = row(keptAuto);
    var keptManualPin = pin(keptManual);
    var keptAutoPin = pin(keptAuto);

    // 손상된 핀의 작성자만 보고 다른 가족의 독립 원본까지 삭제하지 않는다.
    jdbc.update("update diary_location set created_by=9001 where diary_id=?", keptManual);
    var unresolved = new ArrayList<DiaryLocationErasureConflict>();
    var mine = new ArrayList<DiaryLocationErasureTarget>();
    long cursor = 0;
    while (true) {
      // 충돌 행만 든 페이지여도 다음 커서를 받아 뒤쪽 정상 위치를 계속 파기한다.
      var page = targets.list(new ListDiaryLocationErasureTargetsQuery(9001L, null, cursor, 1));
      unresolved.addAll(page.unresolved());
      mine.addAll(page.targets());
      if (!page.hasMore()) break;
      assertThat(page.nextCursor()).isGreaterThan(cursor);
      cursor = page.nextCursor();
    }
    assertThat(unresolved).containsExactly(new DiaryLocationErasureConflict(
        keptManual, DiaryLocationErasureConflict.Reason.SCOPE_CONFLICT));
    assertThat(mine).extracting(DiaryLocationErasureTarget::diaryId).doesNotContain(keptManual);
    assertThat(row(keptManual)).isEqualTo(keptManualRow);
    var unresolvedPin = pin(keptManual);
    assertThat(mine).extracting(DiaryLocationErasureTarget::diaryId)
        .contains(written, formerFamily, legacy, orphan).doesNotHaveDuplicates();
    var usingPhoto = all(null, photo, 1);
    assertThat(usingPhoto).extracting(DiaryLocationErasureTarget::diaryId).containsExactly(written, sharedPhoto);
    var all = new ArrayList<>(mine);
    all.addAll(usingPhoto);
    for (var target : all) {
      assertThat(tx.<EraseDiaryLocationUseCase.Result>execute(s -> erase.erase(target))).isIn(
          EraseDiaryLocationUseCase.Result.ERASED, EraseDiaryLocationUseCase.Result.ALREADY_EMPTY);
    }
    for (long id : List.of(written, formerFamily, sharedPhoto, legacy)) {
      var row = row(id);
      assertThat(row.get("location_mode")).isEqualTo("NONE");
      for (var key : List.of("location_latitude", "location_longitude", "location_place_name", "location_source_asset_id", "location_consent_revision"))
        assertThat(row.get(key)).as(key).isNull();
      assertThat(row.get("version")).isEqualTo(1L);
      assertThat(pinCount(id)).isZero();
    }
    assertThat(pinCount(orphan)).isZero();
    assertThat(jdbc.queryForMap("select title,content,created_by,author_name_snapshot,recorded_date,created_at from diary_entries where id=?", written)).isEqualTo(story);
    assertThat(jdbc.queryForList("select * from diary_attachments where diary_id=?", written)).isEqualTo(attachment);
    assertThat(jdbc.queryForObject("select status from media_assets where id=?", String.class, photo)).isEqualTo("READY");
    assertThat(row(keptManual)).isEqualTo(keptManualRow);
    assertThat(row(keptAuto)).isEqualTo(keptAutoRow);
    assertThat(pin(keptManual)).isEqualTo(unresolvedPin);
    // 미해결 건은 그대로 남겨 완료로 처리하지 않는다. 독립된 다른 가족 데이터는 변하지 않았다.
    jdbc.update("update diary_location set created_by=9002 where diary_id=?", keptManual);
    assertThat(pin(keptManual)).isEqualTo(keptManualPin);
    assertThat(pin(keptAuto)).isEqualTo(keptAutoPin);
    assertThat(tx.<EraseDiaryLocationUseCase.Result>execute(s -> erase.erase(mine.getFirst()))).isEqualTo(EraseDiaryLocationUseCase.Result.ALREADY_EMPTY);
    verifyNoInteractions(address); // 파기 중 외부 좌표 전송을 시작하지 않는다.
  }

  @Test
  @DisplayName("#597-S5 조회 뒤 바뀐 일기·핀은 오래된 파기 대상으로 덮어쓰지 않고 STALE로 남긴다")
  void staleTargetsPreserveNewLocations() {
    long p = pet(9001), id = diary(9001, p);
    var target = one(id);
    jdbc.update("update diary_entries set version=version+1, location_place_name='새 동의의 장소' where id=?", id);
    jdbc.update("update diary_location set source_revision=source_revision+1, place_name='새 동의의 장소' where diary_id=?", id);
    var next = row(id);
    var nextPin = pin(id);
    assertThat(tx.<EraseDiaryLocationUseCase.Result>execute(s -> erase.erase(target))).isEqualTo(EraseDiaryLocationUseCase.Result.STALE);
    assertThat(row(id)).isEqualTo(next);
    assertThat(pin(id)).isEqualTo(nextPin);
    var fresh = one(id);
    jdbc.update("update diary_location set source_revision=source_revision+1 where diary_id=?", id);
    assertThat(tx.<EraseDiaryLocationUseCase.Result>execute(s -> erase.erase(fresh))).isEqualTo(EraseDiaryLocationUseCase.Result.STALE);
    assertThat(row(id)).isEqualTo(next);
    assertThat(pinCount(id)).isOne();

    long orphan = orphanPin(p, 9001);
    var oldTarget = one(orphan);
    var observed = readPin.get(orphan).orElseThrow();
    tx.executeWithoutResult(s -> correctPin.reconcile(
        new com.pawmento.map.application.port.in.ReconcileDiaryLocationCommand(
            orphan, p, 9001L, observed.revision(), observed,
            new com.pawmento.map.application.port.in.DiaryLocationInput(38, 128, "정정한 위치",
                com.pawmento.map.application.port.in.DiaryLocationSnapshot.Source.MANUAL, null))));
    var corrected = pin(orphan);
    assertThat(corrected.get("id")).isEqualTo(oldTarget.pinRowId());
    assertThat(corrected.get("source_revision")).isEqualTo(oldTarget.pinRevision());
    assertThat((Long) corrected.get("mutation_version")).isGreaterThan(oldTarget.pinMutationVersion());
    assertThat(tx.<EraseDiaryLocationUseCase.Result>execute(s -> erase.erase(oldTarget)))
        .isEqualTo(EraseDiaryLocationUseCase.Result.STALE);
    assertThat(pin(orphan)).isEqualTo(corrected);
    // 새 관측값으로 명시적으로 다시 선택한 대상만 정리할 수 있다.
    assertThat(tx.<EraseDiaryLocationUseCase.Result>execute(s -> erase.erase(one(orphan))))
        .isEqualTo(EraseDiaryLocationUseCase.Result.ERASED);

    // 후보 ID를 얻은 뒤 상세를 읽기 전에 소유/사진 범위가 바뀌는 순서를 두 조회 조건에서 확인한다.
    for (boolean byPhoto : List.of(true, false)) {
      long movedPet = pet(9001), nextPet = pet(9001);
      long a = photo(movedPet, 9001), b = photo(movedPet, 9002);
      long moved = orphanPin(movedPet, 9001), following = orphanPin(nextPet, 9001);
      correctPhotoPin(moved, movedPet, 9001, a);
      correctPhotoPin(following, nextPet, 9001, a);
      var changed = new java.util.concurrent.atomic.AtomicBoolean();
      var separate = new TransactionTemplate(tx.getTransactionManager());
      separate.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
      doAnswer(inv -> {
        if (changed.compareAndSet(false, true))
          separate.executeWithoutResult(s -> correctPhotoPin(moved, movedPet, 9002, b));
        return inv.callRealMethod();
      }).when(mapStore).read(moved);
      try {
        var page = targets.list(new ListDiaryLocationErasureTargetsQuery(
            byPhoto ? null : 9001L, byPhoto ? a : null, moved - 1, 1));
        assertThat(changed.get()).isTrue();
        assertThat(page.targets()).isEmpty();
        assertThat(page.unresolved()).isEmpty();
        assertThat(page.nextCursor()).isEqualTo(moved);
        assertThat(page.hasMore()).isTrue();
        var preserved = pin(moved);
        var rest = targets.list(new ListDiaryLocationErasureTargetsQuery(
            byPhoto ? null : 9001L, byPhoto ? a : null, page.nextCursor(), 1));
        assertThat(rest.targets()).extracting(DiaryLocationErasureTarget::diaryId).containsExactly(following);
        assertThat(rest.unresolved()).isEmpty();
        assertThat(tx.<EraseDiaryLocationUseCase.Result>execute(s -> erase.erase(rest.targets().getFirst())))
            .isEqualTo(EraseDiaryLocationUseCase.Result.ERASED);
        assertThat(pinCount(following)).isZero();
        assertThat(pin(moved)).isEqualTo(preserved);
        assertThat(preserved.get("created_by")).isEqualTo(9002L);
        assertThat(preserved.get("source_asset_id")).isEqualTo(b);
      } finally {
        doCallRealMethod().when(mapStore).read(moved);
      }
    }
  }

  @Test
  @DisplayName("#597-S4 [장애] 핀 제거 실패는 원본 NONE·version까지 롤백하고 재시도로 복구하며 독립 트랜잭션 없이는 실행하지 않는다")
  void pinFailureRollsBackOriginal() {
    long p = pet(9001), id = diary(9001, p);
    var target = one(id);
    var before = row(id);
    assertThatThrownBy(() -> erase.erase(target)).isInstanceOf(IllegalTransactionStateException.class);
    doThrow(new DiaryLocationPersistenceUnavailableException(new IllegalStateException("injected")))
        .when(mapStore).remove(id);
    try {
      assertThatThrownBy(() -> tx.execute(s -> erase.erase(target)))
          .isInstanceOf(DiaryLocationPersistenceUnavailableException.class);
      assertThat(row(id)).isEqualTo(before);
      assertThat(pinCount(id)).isOne();
    } finally {
      doCallRealMethod().when(mapStore).remove(id);
    }
    assertThat(tx.<EraseDiaryLocationUseCase.Result>execute(s -> erase.erase(target))).isEqualTo(EraseDiaryLocationUseCase.Result.ERASED);
    assertThat(row(id).get("version")).isEqualTo(1L);
    assertThat(pinCount(id)).isZero();
  }

  @Test
  @DisplayName("#597-S3 [동시성] 원본 파기 뒤 지도 잠금을 기다리는 사이 바뀐 핀은 보존하고 원본 파기도 롤백한다")
  void pinChangesBeforeLock() throws Exception {
    long p = pet(9001), id = diary(9001, p);
    var target = one(id);
    var original = row(id);
    var reached = new CountDownLatch(1);
    var resume = new CountDownLatch(1);
    doAnswer(inv -> {
      reached.countDown();
      if (!resume.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("test timeout");
      return inv.callRealMethod();
    }).when(mapStore).lock(id);
    try (var pool = Executors.newSingleThreadExecutor()) {
      var result = pool.submit(() -> tx.execute(s -> erase.erase(target)));
      try {
        assertThat(reached.await(10, TimeUnit.SECONDS)).isTrue();
        // 별도 커넥션으로 정정된 핀을 먼저 커밋한다.
        jdbc.update("update diary_location set source_revision=99, place_name='정정 위치' where diary_id=?", id);
      } finally {
        resume.countDown();
      }
      assertThatThrownBy(() -> result.get(15, TimeUnit.SECONDS))
          .hasCauseInstanceOf(com.pawmento.diary.application.exception.DiaryVersionConflictException.class);
      assertThat(row(id)).isEqualTo(original);
      assertThat(pin(id).get("source_revision")).isEqualTo(99L);
      assertThat(pin(id).get("place_name")).isEqualTo("정정 위치");
    } finally {
      resume.countDown();
      doCallRealMethod().when(mapStore).lock(id);
    }
  }

  List<DiaryLocationErasureTarget> all(Long author, Long asset, int size) {
    var found = new ArrayList<DiaryLocationErasureTarget>();
    long cursor = 0;
    while (true) {
      var page = targets.list(new ListDiaryLocationErasureTargetsQuery(author, asset, cursor, size));
      assertThat(page.unresolved()).isEmpty();
      found.addAll(page.targets());
      assertThat(page.targets().size()).isLessThanOrEqualTo(size);
      if (!page.hasMore()) return found;
      assertThat(page.nextCursor()).isGreaterThan(cursor);
      cursor = page.nextCursor();
    }
  }

  DiaryLocationErasureTarget one(long id) {
    return all(9001L, null, 100).stream().filter(t -> t.diaryId() == id).findFirst().orElseThrow();
  }

  long pet(long owner) {
    return pets.createReadyPet(owner, "보리", "DOG", null).petId();
  }

  long diary(long member, long pet, Long... photos) {
    return create.create(new CreateDiaryEntryCommand(member, pet, "보존할 본문",
        LocalDate.of(2026, 11, 17), new DiaryWriteFeatures(List.of(photos),
            DiaryLocationChange.manual(37.5, 127.0, "공원")), "보존할 제목")).diaryId();
  }

  void correctPhotoPin(long id, long pet, long member, long asset) {
    var observed = readPin.get(id).orElseThrow();
    tx.executeWithoutResult(s -> correctPin.reconcile(
        new com.pawmento.map.application.port.in.ReconcileDiaryLocationCommand(
            id, pet, member, observed.revision(), observed,
            new com.pawmento.map.application.port.in.DiaryLocationInput(38, 128, "사진 " + asset,
                com.pawmento.map.application.port.in.DiaryLocationSnapshot.Source.PHOTO_EXIF, asset))));
  }

  void automatic(long id, long photo) {
    jdbc.update("update diary_entries set location_mode='AUTO', location_source_asset_id=?, location_consent_revision=1 where id=?", photo, id);
    jdbc.update("update diary_location set source='PHOTO_EXIF', source_asset_id=? where diary_id=?", photo, id);
  }

  long orphanPin(long pet, long author) {
    // 앱 시작 뒤에 생긴 고아 핀을 가정한다. 시작 시 레거시 검사로 숨기지 않는다.
    long id = 1_000_000_000L + pet;
    jdbc.update("insert into diary_location(diary_id,pet_id,created_by,latitude,longitude,place_name,source,source_revision,created_at,updated_at) values(?,?,?,37.5,127,'고아 위치','MANUAL',0,now(),now())", id, pet, author);
    return id;
  }

  long photo(long pet, long owner) {
    var now = clock.instant().minusSeconds(60);
    var asset = MediaAsset.create(owner, pet, "DIARY_ATTACHMENT", "photo", "image/png", 10, UUID.randomUUID().toString(), now);
    asset.begin(now);
    asset.received(new StoredUpload(10, "a".repeat(64)), now);
    asset.validated(new VerifiedMedia(UUID.randomUUID().toString(), "image/png", 10, "a".repeat(64), null, 1, 1, 5L), now);
    return assets.save(asset).getId();
  }

  Map<String, Object> row(long id) { return jdbc.queryForMap("select * from diary_entries where id=?", id); }
  Map<String, Object> pin(long id) { return jdbc.queryForMap("select * from diary_location where diary_id=?", id); }
  long pinCount(long id) { return jdbc.queryForObject("select count(*) from diary_location where diary_id=?", Long.class, id); }
}
